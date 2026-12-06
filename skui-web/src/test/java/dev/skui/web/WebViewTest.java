package dev.skui.web;

import dev.skui.core.Frame;
import dev.skui.core.Skui;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WebViewTest {
    /** A real window with WebView2: a page loads, its title and URL come back, history works. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void loadsPagesInWebView2(@TempDir Path tmp) throws Exception {
        System.setProperty("skui.platform", "win32");
        Path page1 = tmp.resolve("one.html"), page2 = tmp.resolve("two.html");
        java.nio.file.Files.writeString(page1, "<title>Page one</title><a id=a href='two.html'>next</a>");
        java.nio.file.Files.writeString(page2, "<title>Page two</title>");
        // the browser process keeps its profile open a while after closing, so not in @TempDir
        WebView.dataFolder(Path.of(System.getProperty("java.io.tmpdir"), "skui-webview-test"));
        WebView view = new WebView();
        List<String> seen = new ArrayList<>();
        String[] failure = {null};
        long start = System.currentTimeMillis();
        Skui.run(() -> {
            Frame f = new Frame("web test", view);
            f.setSize(500, 400);
            f.show();
            view.navigate(page1.toUri().toString());
            int[] step = {0};
            Skui.every(100, () -> {
                if (view.failure() != null) { failure[0] = view.failure(); f.close(); return; }
                String t = view.title();
                if (step[0] == 0 && t.equals("Page one")) {
                    seen.add(t + " " + view.url());
                    seen.add("dev tools " + view.devToolsEnabled());
                    step[0] = 1;
                    view.navigate(page2.toUri().toString());
                } else if (step[0] == 1 && t.equals("Page two") && view.canGoBack()) {
                    seen.add(t + " " + view.url());
                    step[0] = 2;
                    view.goBack();
                } else if (step[0] == 2 && t.equals("Page one")) {
                    seen.add("back " + view.canGoForward());
                    view.close();
                    f.close();
                }
                if (System.currentTimeMillis() - start > 30_000) { failure[0] = "timed out at step " + step[0]; f.close(); }
            });
        });
        assertNull(failure[0]);
        assertEquals(List.of("Page one " + page1.toUri(), "dev tools false",
                "Page two " + page2.toUri(), "back true"), seen);
    }
}
