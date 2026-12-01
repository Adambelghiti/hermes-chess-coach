package com.hermeschesscoach.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class ChessComResourceTest {
    @Test void usernameAndDateCannotEscapeFixedUpstreamRoutes() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var service = new ChessComService(builder);
        for (String name : new String[]{"../private", "https://example.test", "x?token=y", "x".repeat(26)})
            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> service.getPlayer(name)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.getMonthlyGames("player", 2026, 13)).getStatusCode());
        server.verify();
    }

    @Test void capsUpstreamBodyBeforeUnboundedJsonAllocationAndSanitizesFailure() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.chess.com/pub/player/player"))
                .andRespond(withSuccess("{\"username\":\"" + "x".repeat(4 * 1024 * 1024 + 1) + "\"}", MediaType.APPLICATION_JSON));
        var error = assertThrows(ResponseStatusException.class, () -> new ChessComService(builder).getPlayer("player"));
        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        assertEquals("Chess.com response exceeds the configured limit", error.getReason());
    }
}
