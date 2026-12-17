package com.settlegrid.clearing.web;

import com.settlegrid.clearing.netting.MultilateralNettingService;
import com.settlegrid.clearing.netting.MultilateralNettingService.NettingBatchSummary;
import com.settlegrid.clearing.netting.MultilateralNettingService.NettingPreview;
import com.settlegrid.contracts.domain.CurrencyCode;
import com.settlegrid.contracts.security.AuthenticatedPrincipal;
import com.settlegrid.contracts.security.PiiMaskingUtil;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/netting")
public class NettingController {
    private final MultilateralNettingService nettingService;

    public NettingController(MultilateralNettingService nettingService) {
        this.nettingService = nettingService;
    }

    @GetMapping("/preview")
    public NettingPreview preview(@RequestParam(defaultValue = "USD") CurrencyCode currency) {
        return nettingService.previewQueue(currency);
    }

    @PostMapping("/execute")
    public NettingBatchSummary execute(
            @RequestParam(defaultValue = "USD") CurrencyCode currency,
            @AuthenticationPrincipal AuthenticatedPrincipal principal
    ) {
        return nettingService.executeBatch(currency, PiiMaskingUtil.maskEmail(principal.email()));
    }

    @GetMapping("/batches")
    public List<NettingBatchSummary> batches() {
        return nettingService.listBatches();
    }
}
