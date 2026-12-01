package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ChessArchivesResponse;
import com.hermeschesscoach.dto.ChessGameResponse;
import com.hermeschesscoach.dto.ChessMonthlyGamesResponse;
import com.hermeschesscoach.dto.ChessPlayerResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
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

    @Test
    void shouldReturnNotFoundForUnknownPlayer() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).build();

        server.expect(
                requestTo("https://api.chess.com/pub/player/joueurinexistant")
        ).andRespond(
                withStatus(HttpStatus.NOT_FOUND)
        );

        ChessComService service = new ChessComService(builder);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.getPlayer("joueurinexistant")
        );

        // TODO 1 : vérifier que exception.getStatusCode()
        // est égal à HttpStatus.NOT_FOUND
        assertEquals(HttpStatus.NOT_FOUND , exception.getStatusCode());

        // TODO 2 : vérifier les requêtes du serveur simulé
        server.verify();
    }

    @Test
    void shouldFetchPlayerArchives() {

        RestClient.Builder builder = RestClient.builder();

        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).build();

        server.expect(
                requestTo("https://api.chess.com/pub/player/adam3zwa/games/archives")
        ).andRespond(
                withSuccess("""
                {
                    "archives": [
                        "https://api.chess.com/pub/player/adam3zwa/games/2026/10",
                        "https://api.chess.com/pub/player/adam3zwa/games/2026/11"
                    ]
                }
                """, MediaType.APPLICATION_JSON)
        );

        ChessComService service = new ChessComService(builder);

        ChessArchivesResponse result = service.getArchives("adam3zwa");

        assertEquals(2, result.archives().size());

        server.verify();
    }

    @Test
    void shouldFetchMonthlyGames() {

        // Préparer notre client HTTP
        RestClient.Builder builder = RestClient.builder();

        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).build();

        // Simuler la réponse de Chess.com
        server.expect(
                requestTo(
                        "https://api.chess.com/pub/player/adam3zwa/games/2026/11"
                )
        ).andRespond(
                withSuccess("""
                {
                    "games": [
                        {
                            "url": "https://www.chess.com/game/live/123456",
                            "pgn": "1. e4 e5 2. Nf3 Nc6",
                            "time_class": "bullet",
                            "white": {
                                "username": "adam3zwa",
                                "rating": 832,
                                "result": "win"
                            },
                            "black": {
                                "username": "opponent",
                                "rating": 900,
                                "result": "resigned"
                            }
                        }
                    ]
                }
                """, MediaType.APPLICATION_JSON)
        );

        // Appeler notre vrai service
        ChessComService service = new ChessComService(builder);

        ChessMonthlyGamesResponse response =
                service.getMonthlyGames("adam3zwa", 2026, 11);

        // Vérifier les données
        assertEquals(1, response.games().size());

        ChessGameResponse game = response.games().get(0);

        assertEquals("bullet", game.timeClass());
        assertEquals("adam3zwa", game.white().username());

        server.verify();
    }

    @Test
    void shouldNormalizeUsernamesBeforeCallingChessCom() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).build();

        server.expect(
                requestTo("https://api.chess.com/pub/player/magnuscarlsen")
        ).andRespond(withSuccess("""
                {"username":"magnuscarlsen","title":"GM","url":"https://www.chess.com/member/MagnusCarlsen"}
                """, MediaType.APPLICATION_JSON));
        server.expect(
                requestTo("https://api.chess.com/pub/player/magnuscarlsen/games/archives")
        ).andRespond(withSuccess("""
                {"archives":[]}
                """, MediaType.APPLICATION_JSON));
        server.expect(
                requestTo("https://api.chess.com/pub/player/magnuscarlsen/games/2026/11")
        ).andRespond(withSuccess("""
                {"games":[]}
                """, MediaType.APPLICATION_JSON));

        ChessComService service = new ChessComService(builder);

        assertEquals("magnuscarlsen",
                service.getPlayer("MagnusCarlsen").username());
        assertEquals(0, service.getArchives("MagnusCarlsen").archives().size());
        assertEquals(0,
                service.getMonthlyGames("MagnusCarlsen", 2026, 11).games().size());

        server.verify();
    }
}
