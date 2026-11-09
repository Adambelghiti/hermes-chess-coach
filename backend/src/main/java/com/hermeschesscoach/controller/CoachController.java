package com.hermeschesscoach.controller;

import com.hermeschesscoach.dto.CoachStatusResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/coach")
public class CoachController {

    @GetMapping("/status")
    public CoachStatusResponse getStatus(){
        return new CoachStatusResponse(
                "Hermes Chess Coach",
                "READY",
                "NOT_CONFIGURED",
                "0.1.0"
        );
    }


}
