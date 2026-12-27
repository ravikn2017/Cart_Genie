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
        capture.flushBuffer();

        byte[] body = capture.body();
        String contentType = response.getContentType();
        if (contentType != null && contentType.startsWith(MediaType.TEXT_HTML_VALUE) && body.length > 0) {
            String html = new String(body, StandardCharsets.UTF_8);
            String marker = "<script src=\"";
            int scriptAt = html.indexOf(marker);
            if (scriptAt >= 0) {
                html = html.substring(0, scriptAt) + SCRIPT + html.substring(scriptAt);
                body = html.getBytes(StandardCharsets.UTF_8);
            }
        }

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
        public void flushBuffer() {
            if (writer != null) {
                writer.flush();
            }
        }

        @Override
        public boolean isCommitted() {
            return false;
        }

        private byte[] body() {
            return buffer.toByteArray();
        }
    }
}
