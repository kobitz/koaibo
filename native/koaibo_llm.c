#include "llama.h"
#include "ggml-backend.h"
#include "mtmd.h"
#include "mtmd-helper.h"
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <stdint.h>

#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#define EXPORT __declspec(dllexport)
#else
#include <unistd.h>
#define EXPORT __attribute__((visibility("default")))
#endif

typedef struct {
    struct llama_model *model;
    struct llama_context *ctx;
    mtmd_context *vision;
    const struct llama_vocab *vocab;
    int context;
    int threads;
    int layers;
    int batch_size;
    bool desktop_pacing;
} koa_model;

static void yield_to_desktop(struct llama_context *ctx) {
    llama_synchronize(ctx);
#ifdef _WIN32
    Sleep(2);
#else
    usleep(2000);
#endif
}

#ifdef _WIN32
static bool pace_model_load(float progress, void *data) {
    (void)progress;
    ULONGLONG *last_yield = (ULONGLONG *)data;
    ULONGLONG now = GetTickCount64();
    if (now - *last_yield >= 16) {
        Sleep(2);
        *last_yield = GetTickCount64();
    }
    return true;
}
#endif

static void koa_log(enum ggml_log_level level, const char *text, void *data) {
    (void)data;
    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) fputs(text, stderr);
}

EXPORT void koa_init(const char *backend_dir) {
    llama_log_set(koa_log, NULL);
    mtmd_helper_log_set(koa_log, NULL);
    ggml_backend_load_all_from_path(backend_dir);
    llama_backend_init();
}

EXPORT void koa_close(koa_model *m) {
    if (!m) return;
    if (m->vision) mtmd_free(m->vision);
    if (m->ctx) llama_free(m->ctx);
    if (m->model) llama_model_free(m->model);
    free(m);
}

EXPORT koa_model *koa_open(const char *path, const char *projector, int layers, int threads,
                           int context, int desktop_pacing) {
    koa_model *m = (koa_model *)calloc(1, sizeof(*m));
    if (!m) return NULL;
    struct llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = layers;
    m->desktop_pacing = desktop_pacing != 0;
#ifdef _WIN32
    ULONGLONG last_yield = GetTickCount64();
    if (m->desktop_pacing) {
        mp.progress_callback = pace_model_load;
        mp.progress_callback_user_data = &last_yield;
    }
#endif
    m->model = llama_model_load_from_file(path, mp);
    if (!m->model) { koa_close(m); return NULL; }
    m->vocab = llama_model_get_vocab(m->model);
    struct llama_context_params cp = llama_context_default_params();
    cp.n_ctx = context;
    int batch_limit = m->desktop_pacing ? 64 : 512;
    m->batch_size = context < batch_limit ? context : batch_limit;
    // Non-causal vision models may require all image tokens in one microbatch.
    // Pace text submissions without lowering the context's vision batch capacity.
    cp.n_batch = context < 512 ? context : 512;
    cp.n_ubatch = cp.n_batch;
    cp.offload_kqv = layers != 0;
    cp.op_offload = layers != 0;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    m->ctx = llama_init_from_model(m->model, cp);
    if (!m->ctx) { koa_close(m); return NULL; }
    m->context = context;
    m->threads = threads;
    m->layers = layers;
    if (projector && *projector) {
        struct mtmd_context_params vp = mtmd_context_params_default();
        vp.n_threads = threads;
        vp.use_gpu = layers != 0;
        m->vision = mtmd_init_from_file(projector, m->model, vp);
        if (!m->vision || !mtmd_support_vision(m->vision)) { koa_close(m); return NULL; }
    }
    return m;
}

/* Load a projector only when a screenshot is requested. */
EXPORT int koa_vision(koa_model *m, const char *projector) {
    if (!m || !projector || !*projector) return 0;
    if (m->vision) { mtmd_free(m->vision); m->vision = NULL; }
    struct mtmd_context_params vp = mtmd_context_params_default();
    vp.n_threads = m->threads;
    vp.use_gpu = m->layers != 0;
    m->vision = mtmd_init_from_file(projector, m->model, vp);
    if (m->vision && mtmd_support_vision(m->vision)) return 1;
    if (m->vision) { mtmd_free(m->vision); m->vision = NULL; }
    return 0;
}

/* Returns UTF-8 byte count, or a negative error code. Each call starts with a clean KV cache. */
EXPORT int koa_generate(koa_model *m, const char *system, const char *user,
                        const unsigned char *image, int image_len, int max_tokens,
                        unsigned char *out, int capacity) {
    if (!m || !out || capacity < 1 || max_tokens < 1) return -1;
    if (image_len > 0 && !m->vision) return -2;
    if (!system) system = "";
    if (!user) user = "";
    const char *tmpl = llama_model_chat_template(m->model, NULL);
    const bool gemma = tmpl && strstr(tmpl, "<|turn>") && strstr(tmpl, "<turn|>");
    size_t size = strlen(system) + strlen(user) + 4096;
    char *prompt = (char *)malloc(size);
    if (!prompt) return -1;
    const char *marker = image_len > 0 ? mtmd_get_marker(m->vision) : "";
    if (gemma) {
        // Use the selected GGUF's generation prefix. Some Gemma 4 templates
        // prefill a closed thought channel and others end at the model turn.
        const char *prefill = strstr(tmpl, "<|channel>thought\\n<channel|>")
            ? "<|channel>thought\n<channel|>" : "";
        snprintf(prompt, size, "%s%s%s<|turn>user\n%s%s<turn|>\n<|turn>model\n%s",
            *system ? "<|turn>system\n" : "", system, *system ? "<turn|>\n" : "",
            marker, user, prefill);
    } else {
        struct llama_chat_message msgs[2];
        char *user_media = (char *)malloc(strlen(user) + strlen(marker) + 2);
        if (!user_media) { free(prompt); return -1; }
        sprintf(user_media, "%s%s", marker, user);
        int n = 0;
        if (*system) { msgs[n].role = "system"; msgs[n++].content = system; }
        msgs[n].role = "user"; msgs[n++].content = user_media;
        int written = llama_chat_apply_template(tmpl, msgs, n, true, prompt, (int)size);
        free(user_media);
        if (written < 0 || (size_t)written >= size) { free(prompt); return -3; }
    }
    llama_memory_clear(llama_get_memory(m->ctx), true);
    int n_past = 0;
    int ok = 0;
    if (image_len > 0) {
        struct mtmd_helper_init_opt opt = mtmd_helper_init_opt_default();
        struct mtmd_helper_bitmap_wrapper b = mtmd_helper_bitmap_init_from_buf(
            m->vision, image, (size_t)image_len, false, opt);
        mtmd_input_chunks *chunks = mtmd_input_chunks_init();
        mtmd_input_text text = {prompt, strlen(prompt), true, true};
        const mtmd_bitmap *bits[] = {b.bitmap};
        if (b.bitmap && mtmd_tokenize(m->vision, chunks, &text, bits, 1) == 0 &&
            mtmd_helper_get_n_tokens(chunks) + max_tokens < (size_t)m->context) {
            size_t count = mtmd_input_chunks_size(chunks);
            ok = count > 0;
            for (size_t i = 0; i < count && ok; i++) {
                const mtmd_input_chunk *chunk = mtmd_input_chunks_get(chunks, i);
                int batch = mtmd_input_chunk_get_type(chunk) == MTMD_INPUT_CHUNK_TYPE_TEXT
                    ? m->batch_size : (int)llama_n_batch(m->ctx);
                ok = mtmd_helper_eval_chunk_single(m->vision, m->ctx, chunk, n_past, 0,
                         batch, i + 1 == count, &n_past) == 0;
                if (ok && m->desktop_pacing && i + 1 < count) yield_to_desktop(m->ctx);
            }
        }
        mtmd_input_chunks_free(chunks);
        if (b.bitmap) mtmd_bitmap_free(b.bitmap);
    } else {
        int len = (int)strlen(prompt);
        llama_token *tokens = (llama_token *)malloc(((size_t)len + 16) * sizeof(llama_token));
        if (tokens) {
            int n = llama_tokenize(m->vocab, prompt, len, tokens, len + 16, true, true);
            if (n > 0 && n + max_tokens < m->context) {
                ok = 1;
                for (int i = 0; i < n; i += m->batch_size) {
                    int remaining = n - i;
                    int count = remaining < m->batch_size ? remaining : m->batch_size;
                    if (llama_decode(m->ctx, llama_batch_get_one(tokens + i, count)) != 0) {
                        ok = 0;
                        break;
                    }
                    if (m->desktop_pacing && i + count < n) yield_to_desktop(m->ctx);
                }
                n_past = n;
            }
            free(tokens);
        }
    }
    free(prompt);
    if (!ok) return -4;
    struct llama_sampler *sampler = llama_sampler_init_dist(LLAMA_DEFAULT_SEED);
    if (!sampler) return -1;
    int used = 0;
    llama_token channel_start = LLAMA_TOKEN_NULL;
    llama_token channel_end = LLAMA_TOKEN_NULL;
    if (gemma) {
        if (llama_tokenize(m->vocab, "<|channel>", 10, &channel_start, 1, false, true) != 1)
            channel_start = LLAMA_TOKEN_NULL;
        if (llama_tokenize(m->vocab, "<channel|>", 10, &channel_end, 1, false, true) != 1)
            channel_end = LLAMA_TOKEN_NULL;
    }
    /* Allow room for Gemma's channel header before the visible response. */
    if (gemma && max_tokens <= 1024) max_tokens += 64;
    for (int i = 0; i < max_tokens && n_past < m->context; i++) {
        llama_token t = llama_sampler_sample(sampler, m->ctx, -1);
        if (llama_vocab_is_eog(m->vocab, t)) break;
        int n = llama_token_to_piece(m->vocab, t, (char *)out + used, capacity - used, 0, t == channel_start || t == channel_end);
        if (n < 0) { llama_sampler_free(sampler); return -5; }
        used += n;
        if (llama_decode(m->ctx, llama_batch_get_one(&t, 1)) != 0) {
            llama_sampler_free(sampler); return -4;
        }
        n_past++;
        if (m->desktop_pacing && (i + 1) % 8 == 0) yield_to_desktop(m->ctx);
    }
    llama_sampler_free(sampler);
    return used;
}

/* Optional dedicated embedding model. CPU-only to avoid competing with chat VRAM. */
EXPORT koa_model *koa_embed_open(const char *path, int threads) {
    koa_model *m = (koa_model *)calloc(1, sizeof(*m));
    if (!m) return NULL;
    struct llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    m->model = llama_model_load_from_file(path, mp);
    if (!m->model) { koa_close(m); return NULL; }
    m->vocab = llama_model_get_vocab(m->model);
    struct llama_context_params cp = llama_context_default_params();
    cp.n_ctx = 512;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = threads;
    cp.n_threads_batch = threads;
    cp.embeddings = true;
    cp.offload_kqv = false;
    cp.op_offload = false;
    m->ctx = llama_init_from_model(m->model, cp);
    if (!m->ctx) { koa_close(m); return NULL; }
    return m;
}

EXPORT int koa_embed(koa_model *m, const char *text, float *out, int capacity) {
    if (!m || !text || !out) return -1;
    int dim = llama_model_n_embd_out(m->model);
    if (dim < 1 || dim > capacity) return -1;
    llama_token tokens[512];
    int n = llama_tokenize(m->vocab, text, (int)strlen(text), tokens, 512, true, true);
    if (n <= 0) return -1;
    llama_memory_clear(llama_get_memory(m->ctx), true);
    struct llama_batch batch = llama_batch_get_one(tokens, n);
    int result = llama_model_has_encoder(m->model) && !llama_model_has_decoder(m->model)
        ? llama_encode(m->ctx, batch) : llama_decode(m->ctx, batch);
    if (result != 0) return -1;
    float *vec = llama_get_embeddings_seq(m->ctx, 0);
    if (!vec) return -1;
    memcpy(out, vec, (size_t)dim * sizeof(float));
    return dim;
}
