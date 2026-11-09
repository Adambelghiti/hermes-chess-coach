package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ChessPlayerResponse;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class ChessComService {

    private final RestClient restClient;
    public ChessComService(RestClient.Builder builder) {
        this.restClient = builder
                .baseUrl("https://api.chess.com/pub")
                .defaultHeader("User-Agent", "HermesChessCoach/0.1")
                .build();
    }

    public ChessPlayerResponse getPlayer(String username){
        return restClient.get()
                .uri("/player/{username}",username)
                .retrieve()
                .body(ChessPlayerResponse.class);
    }
}
