package pl.eppka.crm.session;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The session cookie: HttpOnly, SameSite=Strict, no Max-Age (expiry lives inside the signed token).
 * The legacy system used {@code crm_sesja}; this backend uses {@code crm_sesja_nowa}, so the two never mix.
 */
@Component
public class SessionCookies {

    public static final String NAME = "crm_sesja_nowa";

    public Optional<String> read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(cookie -> NAME.equals(cookie.getName()))
                .map(Cookie::getValue)
                .findFirst();
    }

    public String issue(String token, boolean secure) {
        return base(token, secure).build().toString();
    }

    public String clear(boolean secure) {
        return base("", secure).maxAge(0).build().toString();
    }

    private static ResponseCookie.ResponseCookieBuilder base(String value, boolean secure) {
        return ResponseCookie.from(NAME, value).path("/").httpOnly(true).sameSite("Strict").secure(secure);
    }
}
