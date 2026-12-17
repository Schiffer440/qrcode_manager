package com.example.qrcode_manager.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * CORS derrière le proxy Netlify (ADR 0015) : le navigateur envoie {@code Origin: <site Netlify>} sur
 * un POST, et la requête arrive à Spring avec l'hôte de Render. Elle doit passer si le site est
 * déclaré dans {@code app.cors.origines}, et être refusée sinon.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.cors.origines=https://autre.exemple.fr, https://front.exemple.fr")
class CorsTest {

    private static final String FRONT = "https://front.exemple.fr";

    @Autowired private MockMvc mvc;

    /** Requête telle que le proxy la transmet : hôte du back, origine du site qui l'a émise. */
    private static MockHttpServletRequestBuilder connexionRelayee(String origine) {
        return post("/api/auth/login")
            .secure(true)
            .header("Host", "emargement-api.onrender.com")
            .header("Origin", origine)
            .contentType(MediaType.APPLICATION_JSON)
            // Corps invalide : on vérifie que la requête atteint le contrôleur (400), sans compte en base.
            .content("{\"mail\":\"\",\"motDePasse\":\"\"}");
    }

    @Test
    void uneRequeteDuSiteDeclareAtteintLApi() throws Exception {
        mvc.perform(connexionRelayee(FRONT))
            .andExpect(status().isBadRequest())
            .andExpect(header().string("Access-Control-Allow-Origin", FRONT));
    }

    @Test
    void uneRequeteDUnAutreSiteEstRefusee() throws Exception {
        mvc.perform(connexionRelayee("https://pirate.exemple.fr"))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void lePrevolDuSiteDeclareAutoriseLEnTeteAuthorization() throws Exception {
        mvc.perform(options("/api/cours/1/signature")
                .header("Origin", FRONT)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", FRONT));
    }

    @Test
    void lesOriginesSontNettoyeesEtLeJokerRefuse() {
        assertThat(new CorsProperties(List.of(" https://a.fr ", "")).origines()).containsExactly("https://a.fr");
        assertThat(new CorsProperties(null).origines()).isEmpty();
        assertThatThrownBy(() -> new CorsProperties(List.of("*"))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new CorsProperties(List.of("https://*.netlify.app")))
            .isInstanceOf(IllegalStateException.class);
    }
}
