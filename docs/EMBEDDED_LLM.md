# Built-in language models

On Windows x64, Koaibo loads llama.cpp into the JVM through its native bridge. No Ollama installation, server or network connection is needed for inference.

## Setup

Open AI Settings and select Built-in llama.cpp. Download the default Gemma 4 E2B IT QAT model and projector with the download button, then save settings. The download is approximately 4.34 GB and verifies the official SHA-256 hashes. Files are saved under models/ in the working directory. The download requires internet access once.

For another model, enter the path to a compatible instruct GGUF. Screen analysis also requires the matching llama.cpp multimodal projector. Text-only models work without a projector. Supported architectures and chat templates depend on the pinned llama.cpp version. A separate pooled embedding GGUF can be configured for semantic drive search. Keyword search remains available without one.

The runtime shares one chat model across mascots. The projector loads on the first image request. GPU layers -1 uses available GPU offload, 0 selects CPU-only inference. CPU threads and context size can be adjusted in settings. GPU support uses Vulkan and requires a compatible installed graphics driver. Model memory is separate from the Java heap. Larger context sizes consume more memory.

**Prioritize desktop responsiveness** is enabled by default (`EmbeddedDesktopPacing=true`). The thinking animation stays visible while a direct request waits up to five seconds for CPU and GPU headroom. Background requests wait under load and can expire. Smaller inference batches and short pauses give other work time to run. Loading large tensors and encoding an image can still cause GPU contention.

Existing installations retain their provider settings. Select Built-in llama.cpp to migrate. Ollama and OpenAI-compatible providers remain optional. Model files are user data and are excluded from the release payload.

## Native build

The shipped runtime is llama.cpp b13408, commit `7dcd1aff83d2f34f4187b7c38f5e3c84554e5ee4`, Windows Vulkan x64. CPU backends are included. The bridge was compiled with Zig 0.17.1. Licenses are in native/bin/llm. The JAR includes them and the checksum manifest.

To rebuild, obtain the matching llama.cpp source checkout and the official `llama-b13408-bin-win-vulkan-x64.zip` release archive. Run `native/build-llm.ps1 -LlamaSource <checkout> -RuntimeZip <archive> -Zig <zig.exe>`. The script verifies the source commit and archive checksum. Review the DLL and manifest changes together when upgrading. Native API changes may require bridge changes.

The model source is [Google's official GGUF repository](https://huggingface.co/google/gemma-4-E2B-it-qat-q4_0-gguf), pinned to revision `675cff42a74c774d6cb76f76d8eacb49b48c9b93`. Native binaries are extracted into a checksum-verified cache in the system temporary directory.
