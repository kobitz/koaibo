package com.group_finity.mascot.assistant;

import com.group_finity.mascot.LinuxSecrets;
import java.nio.file.*;
import java.util.Properties;

/** Runs only in the disposable Ubuntu test session. */
public class AssistantProbe {
    public static void main(String[] args) throws Exception {
        if (!"isolated".equals(System.getenv("KOAIBO_PROBE"))) throw new AssertionError();
        String result = EmbeddedLlm.generate(args[0], "", 0, 2, 512, "",
                "Once upon a time", null, 24, true);
        EmbeddedLlm.close();
        if (result.isBlank()) throw new AssertionError("Empty CPU generation");
        System.out.println("PASS llama.cpp CPU inference and unload");

        try (var wav = CloudSpeech.decode(CloudSpeech.localSpeech("Local speech test"), true)) {
            if (wav.readNBytes(1024).length != 1024) throw new AssertionError("No PCM");
        }
        System.out.println("PASS offline voice synthesis");
        String value = java.util.UUID.randomUUID().toString();
        AiSettings.storeApiKey("");
        AiSettings.storeApiKey(value);
        AiSettings.loadKeyring();
        if (!value.equals(AiSettings.storedApiKey())) throw new AssertionError("API key reload");
        if (!value.equals(LinuxSecrets.read(LinuxSecrets.API)) || Files.exists(Path.of("conf/api.properties")))
            throw new AssertionError("API key outside keyring");
        AiSettings.storeApiKey("");
        if (LinuxSecrets.exists(LinuxSecrets.API)) throw new AssertionError("credential retained");
        Properties p = new Properties();
        p.setProperty("HERMES_API_KEY", value);
        IntegrationConfig.save(p);
        if (!IntegrationConfig.keys().equals(p) || LinuxSecrets.read("integrations").isEmpty())
            throw new AssertionError("Integration credentials");
        LinuxSecrets.save("integrations", "");
        System.out.println("PASS API and integration keyring round trips");
        System.exit(0);
    }
}
