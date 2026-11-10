package com.hermeschesscoach.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChessGameResponseTest {

    @Test
    void shouldDeserializeTimeClass() {

        String json = """
            {
                "url": "https://www.chess.com/game/live/123",
                "pgn": "1. e4 e5",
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
            """;

        JsonMapper mapper = new JsonMapper();

        ChessGameResponse game =
                mapper.readValue(json, ChessGameResponse.class);

        assertEquals("bullet", game.timeClass());
    }
}