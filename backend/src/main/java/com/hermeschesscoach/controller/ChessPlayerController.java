package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.ChessArchivesResponse;
import com.hermeschesscoach.dto.ChessMonthlyGamesResponse;
import com.hermeschesscoach.dto.ChessPlayerResponse;
import com.hermeschesscoach.service.ChessComService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/players")
public class ChessPlayerController {

    private final ChessComService chessComService;

    public ChessPlayerController(ChessComService chessComService) {
        this.chessComService = chessComService;
    }

    @GetMapping("/{username}")
    public ChessPlayerResponse getPlayer(
            @PathVariable String username
    ){
        return chessComService.getPlayer(username);
    }

    @GetMapping("/{username}/archives")
    public ChessArchivesResponse getArchives(
            @PathVariable String username) {
        return chessComService.getArchives(username);
    }

    @GetMapping("/{username}/games/{year}/{month}")
    public ChessMonthlyGamesResponse getMonthlyGames(
            @PathVariable String username,
            @PathVariable int year,
            @PathVariable int month
    ){
        return chessComService.getMonthlyGames(username,year,month);
    }
}
