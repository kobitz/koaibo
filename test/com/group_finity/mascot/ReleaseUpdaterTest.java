package com.group_finity.mascot;

import java.io.IOException;

public final class ReleaseUpdaterTest {
    private static final String SHA = "a0".repeat(32);
    private static final String RELEASE = """
        {"draft":false,"prerelease":false,"tag_name":"v2.10.1","assets":[
            {"name":"source.zip"},
            {"name":"koaibo-Setup-2.10.1.exe","state":"uploaded","size":4321,
             "browser_download_url":"https://github.com/kobitz/koaibo/releases/download/v2.10.1/koaibo-Setup-2.10.1.exe",
             "digest":"sha256:%s"}]}
        """.formatted(SHA);

    public static void main(String[] args) throws Exception {
        assert ReleaseUpdater.compare("2.10.0","2.9.9")>0;
        assert ReleaseUpdater.compare("2.2.1","2.2.0")>0;
        assert ReleaseUpdater.compare("1.99.9","2.0.0")<0;
        assert ReleaseUpdater.parse(RELEASE,"2.10.1")==null;
        assert ReleaseUpdater.parse(RELEASE,"3.0.0")==null;
        var update = ReleaseUpdater.parse(RELEASE,"2.2.0");
        assert update.version().equals("2.10.1") && update.sha256().equals(SHA) && update.size()==4321;
        assert update.url().endsWith("/v2.10.1/"+update.filename());
        reject(RELEASE.replace("false","true"));
        reject(RELEASE.replace("v2.10.1","v2.10.1-beta"));
        reject(RELEASE.replace("https://","http://"));
        reject(RELEASE.replace("kobitz/koaibo","mkpka/koaibo-hermes"));
        reject(RELEASE.replace("github.com","github.com.example.org"));
        reject(RELEASE.replace(SHA,"000"));
        reject(RELEASE.replace("uploaded","new"));
        reject(RELEASE.replace("4321","999999999"));
        reject(RELEASE.replace(".exe",".bat"));
        reject("{}");
        if (args.length != 0) {
            assert "2.2.0".equals(ReleaseUpdater.VERSION) : ReleaseUpdater.VERSION;
            var latest = ReleaseUpdater.check("2.1.5");
            assert latest.sha256().equalsIgnoreCase(args[0]);
            assert ReleaseUpdater.check(ReleaseUpdater.VERSION)==null;
            System.out.println("Published release and installer digest verified");
        }
    }

    private static void reject(String json) throws Exception {
        try {
            ReleaseUpdater.parse(json,"2.2.0");
            throw new AssertionError("Unsafe or incompatible release accepted");
        } catch (IOException expected) {}
    }
}
