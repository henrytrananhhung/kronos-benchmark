package com.kronos.benchmark.worker.launcher;

import com.kronos.benchmark.worker.launcher.Status.State;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import lombok.RequiredArgsConstructor;

/** The texts of the one page. Its short script only loads the whole page again. What it says always comes from here. */
@RequiredArgsConstructor
final class LauncherPage {

    private static final String FRAME = frame();
    /** For the browser: the only script that it may run. */
    static final String SCRIPT = "'sha256-" + fingerprint(FRAME.substring(FRAME.indexOf("<script>") + "<script>".length(),
            FRAME.indexOf("</script>"))) + "'";
    private static final String WAKE_UP = """
            <form class="actions" method="post" action="/start">
              <button class="button">Wake Up</button> <span class="hint">takes about 2 minutes</span>
            </form>""";
    private static final String LOOKS_AGAIN = " This page looks again by itself.";
    private static final String TELL = " If this lasts, tell a Kronos administrator.";

    /** The address of the portal. */
    private final String portal;

    /** @param notice what became of the person's wish, or null */
    String of(Status status, String person, String notice) {
        return page(title(status.state()), person, (notice == null ? "" : notice(notice))
                + "<h1>" + title(status.state()) + "</h1>\n" + content(status), again(status.state()));
    }

    static String problem(String title, String text) {
        return page(title, "", "<h1>" + title + "</h1>\n<p>" + text + "</p>", 0);
    }

    /** Seconds until the browser asks again, or 0 when nothing changes by itself. */
    private static int again(State state) {
        return switch (state) {
            case ON, OFF, DID_NOT_START -> 0;
            case MACHINE_STARTING, KRONOS_STARTING, CLOSED, STOPPING -> 4;
            case MAINTENANCE, NOT_ANSWERING, UNKNOWN -> 30;
        };
    }

    private static String title(State state) {
        return switch (state) {
            case ON, CLOSED -> "Kronos is on";
            case OFF, DID_NOT_START -> "Kronos is off";
            case MACHINE_STARTING, KRONOS_STARTING -> "Kronos is starting";
            case STOPPING -> "Kronos is stopping";
            case MAINTENANCE -> "Kronos is off for maintenance";
            case NOT_ANSWERING -> "Kronos does not answer";
            case UNKNOWN -> "Nothing is known about Kronos";
        };
    }

    private String content(Status status) {
        return switch (status.state()) {
            case ON -> "<p>" + (status.since() == null ? "" : "On for " + inWords(status.since()) + ". ")
                    + "It runs until an administrator stops it.</p>\n" + """
                    <p class="actions">
                      <a class="button" href="%1$s/">Open Kronos</a>
                      <a class="button quiet" id="stop" href="%1$s/admin/stop" target="_blank" rel="noopener">Stop</a>
                      <span class="hint">administrators only, in a new tab</span>
                    </p>""".formatted(portal);
            case OFF -> "<p>Applications, settings and reports are kept.</p>\n" + WAKE_UP;
            case DID_NOT_START -> notice("The last start did not work: the machine is off again. Google Cloud may have"
                    + " no free machine right now. Try again in a few minutes." + TELL)
                    + "<p>Applications, settings and reports are kept.</p>\n" + WAKE_UP;
            case MACHINE_STARTING -> steps("… The machine is starting", "Kronos follows", status.since());
            case KRONOS_STARTING -> steps("✓ The machine is on", "… Kronos is starting", status.since());
            case CLOSED -> "<p>Its machine is on, but Kronos does not answer right now. It may be stopping or starting again."
                    + LOOKS_AGAIN + "</p>";
            case STOPPING -> "<p>In about a minute it can be started again." + LOOKS_AGAIN + "</p>";
            case MAINTENANCE -> "<p>An administrator is working on it, and nobody can start it until then."
                    + LOOKS_AGAIN + "</p>";
            case NOT_ANSWERING -> "<p>Its machine is on. Kronos may be switching off or starting again, which takes a few"
                    + " minutes." + LOOKS_AGAIN + TELL + "</p>";
            case UNKNOWN -> "<p>Google Cloud did not give a usable answer." + LOOKS_AGAIN + TELL + "</p>";
        };
    }

    private static String steps(String machine, String kronos, Duration since) {
        return "<ul>\n  <li>" + machine + "</li>\n  <li>" + kronos + "</li>\n</ul>\n<p>"
                + (since == null ? "This takes about 2 minutes." : String.format(Locale.ROOT, "%d:%02d of about 2 minutes.",
                        Math.max(0, since.toSeconds()) / 60, Math.max(0, since.toSeconds()) % 60)) + LOOKS_AGAIN + "</p>";
    }

    private static String notice(String text) {
        return "<p class=\"notice\">" + text + "</p>\n";
    }

    private static String inWords(Duration duration) {
        long minutes = Math.max(0, duration.toMinutes());
        return minutes == 0 ? "less than a minute"
                : (minutes < 60 ? "" : minutes / 60 + " h ") + minutes % 60 + " min";
    }

    private static String page(String title, String person, String content, int again) {
        return FRAME.replace("{{title}}", title).replace("{{again}}", String.valueOf(again)).replace("{{content}}", content)
                .replace("{{person}}", escape(person));
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String frame() {
        try (InputStream file = LauncherPage.class.getResourceAsStream("/launcher.html")) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String fingerprint(String text) {
        try {
            return Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
