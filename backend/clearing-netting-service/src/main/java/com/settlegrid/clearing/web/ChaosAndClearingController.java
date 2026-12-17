package com.settlegrid.clearing.web;

import com.settlegrid.clearing.domain.ClearingInstructionEntity;
import com.settlegrid.clearing.rail.ClearingSwitchService;
import com.settlegrid.contracts.dto.ClearingDtos.ChaosConfigDto;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class ChaosAndClearingController {
    private final ClearingSwitchService clearingSwitchService;

    public ChaosAndClearingController(ClearingSwitchService clearingSwitchService) {
        this.clearingSwitchService = clearingSwitchService;
    }

    @GetMapping("/clearing/instructions")
    public List<ClearingInstructionEntity> instructions() {
        return clearingSwitchService.recentInstructions();
    }

    @GetMapping("/chaos")
    public ChaosConfigDto getChaos() {
        return clearingSwitchService.getChaosConfig();
    }

    @PutMapping("/chaos")
    public ChaosConfigDto updateChaos(@Valid @RequestBody ChaosConfigDto request) {
        return clearingSwitchService.updateChaosConfig(request);
    }
}
