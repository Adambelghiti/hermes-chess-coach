package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ChessPlayerResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ChessComServiceTest {

    @Test
    void shouldFetchPlayerProfile() {
        // 1. Préparer le client HTTP
        RestClient.Builder builder = RestClient.builder();

        // 2. Créer un faux serveur HTTP
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).build();

        // 3. Définir la réponse simulée
        server.expect(
                requestTo("https://api.chess.com/pub/player/hikaru")
        ).andRespond(
                withSuccess("""
                    {
                        "username": "hikaru",
                        "title": "GM",
                        "url": "https://www.chess.com/member/Hikaru"
                    }
                    """, MediaType.APPLICATION_JSON)
        );

        // 4. Exécuter notre service
        ChessComService service = new ChessComService(builder);
        ChessPlayerResponse result = service.getPlayer("hikaru");

        // 5. Vérifier le résultat
        assertEquals("hikaru", result.username());
        assertEquals("GM", result.title());

        server.verify();
    }
}