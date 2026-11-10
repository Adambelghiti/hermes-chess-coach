package com.hermeschesscoach.service;

import com.hermeschesscoach.dto.ChessArchivesResponse;
import com.hermeschesscoach.dto.ChessMonthlyGamesResponse;
import com.hermeschesscoach.dto.ChessPlayerResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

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
        try {
            return restClient.get()
                    .uri("/player/{username}",username)
                    .retrieve()
                    .body(ChessPlayerResponse.class);

        } catch ( HttpClientErrorException.NotFound ex) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Chess.com player not found: "+ username,
                    ex
            );
        }
    }

    public ChessArchivesResponse getArchives(String username){
        return restClient.get()
                .uri("/player/{username}/games/archives",username)
                .retrieve()
                .body(ChessArchivesResponse.class);
    }

    public ChessMonthlyGamesResponse getMonthlyGames(String username, int year, int month){
        return restClient.get()
                .uri("/player/{username}/games/{year}/{month}",username,year,String.format("%02d",month))
                .retrieve()
                .body(ChessMonthlyGamesResponse.class);
    }
}
