package br.com.centralconvenios.mock.support;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints só de teste, para exercitar os filtros HMAC isoladamente. Registrado via @Import. */
@RestController
public class EcoController {

    @GetMapping(path = "/teste/eco", produces = MediaType.APPLICATION_JSON_VALUE)
    public String ecoGet(@RequestParam(defaultValue = "") String x) {
        return "{\"x\":\"" + x + "\"}";
    }

    @PostMapping(path = "/teste/eco", produces = MediaType.APPLICATION_JSON_VALUE)
    public String ecoPost(@RequestBody String corpo) {
        return corpo;
    }

    @GetMapping(path = "/admin/teste-eco", produces = MediaType.APPLICATION_JSON_VALUE)
    public String ecoAdmin() {
        return "{\"admin\":true}";
    }
}
