package pl.eppka.crm.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Liveness probe for Docker ({@code /zdrowie}) and a plain 404 for every unknown path. */
@RestController
class HealthController {

    @GetMapping("/zdrowie")
    ResponseEntity<byte[]> health() {
        return PlainText.of(200, "ok");
    }

    @RequestMapping("/**")
    ResponseEntity<byte[]> unknownPath() {
        return PlainText.notFound();
    }
}
