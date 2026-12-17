package com.settlegrid.clearing.web;

import com.settlegrid.clearing.rail.ClearingSwitchService;
import com.settlegrid.contracts.dto.ClearingDtos.ClearingSubmissionResponse;
import com.settlegrid.contracts.dto.ClearingDtos.SubmitClearingRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/clearing")
public class InternalClearingController {
    private final ClearingSwitchService clearingSwitchService;

    public InternalClearingController(ClearingSwitchService clearingSwitchService) {
        this.clearingSwitchService = clearingSwitchService;
    }

    @PostMapping("/submit")
    public ClearingSubmissionResponse submit(@Valid @RequestBody SubmitClearingRequest request) {
        return clearingSwitchService.submitClearing(request);
    }
}
