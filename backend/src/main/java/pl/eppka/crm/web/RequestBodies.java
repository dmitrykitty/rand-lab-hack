package pl.eppka.crm.web;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import pl.eppka.crm.api.ApiException;

/** Reads a request body declared by Content-Length, refusing anything above the limit before reading it. */
public final class RequestBodies {

    private RequestBodies() {
    }

    public static byte[] read(HttpServletRequest request, long limit) throws IOException {
        long length = request.getContentLengthLong();
        if (length > limit) {
            throw new ApiException(413, "Żądanie jest za duże.");
        }
        if (length <= 0) {
            return new byte[0];
        }
        try (InputStream in = request.getInputStream()) {
            return in.readNBytes((int) length);
        }
    }
}
