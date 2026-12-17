package com.settlegrid.ledger.service;

import com.settlegrid.contracts.crypto.DigestUtil;
import com.settlegrid.ledger.domain.AuditLogEntity;
import com.settlegrid.ledger.repository.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Append-only cryptographic SHA-256 hash-chained audit trail with live verification.
 */
@Service
public class AuditChainService {
    public static final String GENESIS_HASH =
            "0000000000000000000000000000000000000000000000000000000000000000";

    private final AuditLogRepository auditLogRepository;
    private final AuditChainLockProvider lockProvider;

    public AuditChainService(AuditLogRepository auditLogRepository, AuditChainLockProvider lockProvider) {
        this.auditLogRepository = auditLogRepository;
        this.lockProvider = lockProvider;
    }

    @Transactional
    public AuditLogEntity append(String eventType, String actorMasked, String correlationId, String rawPayload) {
        lockProvider.acquireChainLock();
        AuditLogEntity previous = auditLogRepository.findTopByOrderBySeqNumDesc().orElse(null);
        long nextSeq = previous == null ? 1L : previous.getSeqNum() + 1L;
        String prevHash = previous == null ? GENESIS_HASH : previous.getChainHash();
        String payloadHash = DigestUtil.sha256Hex(rawPayload == null ? "" : rawPayload);
        String chainHash = computeChainHash(nextSeq, eventType, actorMasked, correlationId, payloadHash, prevHash);

        AuditLogEntity entry = new AuditLogEntity(
                UUID.randomUUID(),
                nextSeq,
                eventType,
                actorMasked,
                correlationId,
                payloadHash,
                prevHash,
                chainHash,
                Instant.now()
        );
        return auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public AuditVerificationReport verifyChain() {
        List<AuditLogEntity> entries = auditLogRepository.findAllByOrderBySeqNumAsc();
        String expectedPrev = GENESIS_HASH;
        long expectedSeq = 1L;

        for (AuditLogEntity entry : entries) {
            if (entry.getSeqNum() != expectedSeq) {
                return new AuditVerificationReport(false, entries.size(), entry.getSeqNum(),
                        "Sequence gap detected at seqNum=" + entry.getSeqNum(), Instant.now());
            }
            if (!expectedPrev.equals(entry.getPrevHash())) {
                return new AuditVerificationReport(false, entries.size(), entry.getSeqNum(),
                        "Broken prevHash link at seqNum=" + entry.getSeqNum(), Instant.now());
            }
            String recomputed = computeChainHash(
                    entry.getSeqNum(),
                    entry.getEventType(),
                    entry.getActorMasked(),
                    entry.getCorrelationId(),
                    entry.getPayloadHash(),
                    entry.getPrevHash()
            );
            if (!recomputed.equals(entry.getChainHash())) {
                return new AuditVerificationReport(false, entries.size(), entry.getSeqNum(),
                        "Hash mismatch (tampering detected) at seqNum=" + entry.getSeqNum(), Instant.now());
            }
            expectedPrev = entry.getChainHash();
            expectedSeq++;
        }

        String headHash = entries.isEmpty() ? GENESIS_HASH : entries.get(entries.size() - 1).getChainHash();
        return new AuditVerificationReport(true, entries.size(), null, "Chain intact; head=" + headHash, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<AuditLogEntity> recentEntries() {
        return auditLogRepository.findTop100ByOrderBySeqNumDesc();
    }

    public static String computeChainHash(
            long seqNum,
            String eventType,
            String actorMasked,
            String correlationId,
            String payloadHash,
            String prevHash
    ) {
        String canonical = seqNum + "|" + eventType + "|" + actorMasked + "|"
                + correlationId + "|" + payloadHash + "|" + prevHash;
        return DigestUtil.sha256Hex(canonical);
    }

    public record AuditVerificationReport(
            boolean valid,
            int totalRecordsVerified,
            Long firstBrokenSeqNum,
            String summary,
            Instant verifiedAt
    ) {
    }
}
