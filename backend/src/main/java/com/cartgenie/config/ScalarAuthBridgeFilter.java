package com.cartgenie.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Adds a small script to the Scalar page. After a login, register or refresh call on that page, the
 * script fills the returned access token into the bearer field.
 */
@Component
public class ScalarAuthBridgeFilter extends OncePerRequestFilter {

    private static final String SCRIPT = loadScript();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !"GET".equals(request.getMethod()) || !("/scalar".equals(path) || "/scalar/".equals(path));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        CapturingResponse capture = new CapturingResponse(response);
        filterChain.doFilter(request, capture);
        // Text written through the writer may still be held there, so push it into the buffer
        // first.
        capture.flushBuffer();

        byte[] body = capture.body();
        String contentType = response.getContentType();
        if (contentType != null && contentType.startsWith(MediaType.TEXT_HTML_VALUE) && body.length > 0) {
            String html = new String(body, StandardCharsets.UTF_8);
            // Insert before the page's first external script, so the bridge wraps window.fetch
            // before Scalar loads.
            String marker = "<script src=\"";
            int scriptAt = html.indexOf(marker);
            if (scriptAt >= 0) {
                html = html.substring(0, scriptAt) + SCRIPT + html.substring(scriptAt);
                body = html.getBytes(StandardCharsets.UTF_8);
            }
        }

        // The body may have grown, so the length is set from the final bytes.
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    private static String loadScript() {
        try {
            String source = new String(
                    new ClassPathResource("scalar/auth-bridge.js").getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8
            );
            return "<script>\n" + source + "\n</script>\n";
        } catch (IOException ex) {
            throw new IllegalStateException("Missing scalar/auth-bridge.js", ex);
        }
    }

    /** Holds the page in memory so the filter can change it before anything reaches the client. */
    private static final class CapturingResponse extends HttpServletResponseWrapper {

        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private ServletOutputStream outputStream;
        private PrintWriter writer;

        private CapturingResponse(HttpServletResponse response) {
            super(response);
        }

        @Override
        public ServletOutputStream getOutputStream() {
            if (outputStream == null) {
                outputStream = new ServletOutputStream() {
                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    // Writes only go to memory and never block, so there is nothing to notify.
                    public void setWriteListener(WriteListener listener) {
                    }

                    @Override
                    public void write(int b) {
                        buffer.write(b);
                    }
                };
            }
            return outputStream;
        }

        @Override
        public PrintWriter getWriter() {
            if (writer == null) {
                writer = new PrintWriter(new OutputStreamWriter(buffer, StandardCharsets.UTF_8), false);
            }
            return writer;
        }

        @Override
        // Flush only into the memory buffer. Flushing the real response would commit it before the
        // script is added.
        public void flushBuffer() {
            if (writer != null) {
                writer.flush();
            }
        }

        @Override
        // Nothing has been sent yet, so downstream code may still change the response.
        public boolean isCommitted() {
            return false;
        }

        private byte[] body() {
            return buffer.toByteArray();
        }
    }
}
