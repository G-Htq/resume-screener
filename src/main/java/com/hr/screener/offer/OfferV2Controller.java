package com.hr.screener.offer;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.hr.screener.auth.CurrentUserContext;
import com.hr.screener.entity.Offer;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Offer V2 REST API。
 *
 * <p>前缀：/api/hr/offers-v2
 */
@RestController
@RequestMapping("/api/hr/offers-v2")
@SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
public class OfferV2Controller {

    private final OfferServiceV2 offerService;
    private final OnboardingService onboardingService;
    private final CurrentUserContext currentUser;

    public OfferV2Controller(OfferServiceV2 offerService, OnboardingService onboardingService,
                             CurrentUserContext currentUser) {
        this.offerService = offerService;
        this.onboardingService = onboardingService;
        this.currentUser = currentUser;
    }

    // ===== Offer CRUD + 状态机 =====

    @PostMapping
    public ResponseEntity<Offer> create(@RequestBody CreateOfferRequest req) {
        return ResponseEntity.ok(offerService.createOffer(new OfferServiceV2.CreateOfferCommand(
                req.candidatePositionId(), req.positionName(),
                req.salaryBase(), req.salaryMonthCount(), req.benefits(),
                req.expectedEntryDate(), req.probationMonths(),
                req.workLocation(), req.employmentType(), currentUser.requireUserId())));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Offer> get(@PathVariable Long id) {
        return ResponseEntity.ok(offerService.getOffer(id));
    }

    @GetMapping
    public ResponseEntity<List<Offer>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long candidatePositionId) {
        if (candidatePositionId != null) {
            return ResponseEntity.ok(offerService.listByCandidatePosition(candidatePositionId));
        }
        if (status != null) {
            return ResponseEntity.ok(offerService.listByStatus(status));
        }
        return ResponseEntity.ok(List.of());
    }

    @PostMapping("/{id}/submit-approval")
    public ResponseEntity<?> submitApproval(@PathVariable Long id, @RequestBody SubmitApprovalRequest req) {
        return ResponseEntity.ok(offerService.submitForApproval(id, req.payload(), currentUser.requireUserId()));
    }

    @PostMapping("/{id}/approve")
    public ResponseEntity<Offer> approve(@PathVariable Long id, @RequestBody ApproveRequest req) {
        return ResponseEntity.ok(offerService.approve(id, currentUser.requireUserId(), req.comment()));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<Offer> reject(@PathVariable Long id, @RequestBody RejectRequest req) {
        return ResponseEntity.ok(offerService.reject(id, currentUser.requireUserId(), req.reason()));
    }

    @PostMapping("/{id}/generate-document")
    public ResponseEntity<?> generateDocument(@PathVariable Long id, @RequestBody GenerateDocumentRequest req) {
        return ResponseEntity.ok(offerService.generateDocument(new OfferServiceV2.GenerateDocumentCommand(
                id, req.documentType(), req.templateVersion(), currentUser.requireUserId())));
    }

    @PostMapping("/{id}/send")
    public ResponseEntity<Offer> send(@PathVariable Long id, @RequestBody SendOfferRequest req) {
        return ResponseEntity.ok(offerService.send(new OfferServiceV2.SendOfferCommand(
                id, req.channel(), req.recipient(), req.documentId(), currentUser.requireUserId())));
    }

    @PostMapping("/{id}/accept")
    public ResponseEntity<Offer> accept(@PathVariable Long id) {
        return ResponseEntity.ok(offerService.accept(id, currentUser.requireUserId()));
    }

    @PostMapping("/{id}/decline")
    public ResponseEntity<Offer> decline(@PathVariable Long id, @RequestBody RejectRequest req) {
        return ResponseEntity.ok(offerService.decline(id, currentUser.requireUserId(), req.reason()));
    }

    @PostMapping("/{id}/expire")
    public ResponseEntity<Offer> expire(@PathVariable Long id, @RequestBody RejectRequest req) {
        return ResponseEntity.ok(offerService.expire(id, currentUser.requireUserId(), req.reason()));
    }

    @GetMapping("/{id}/documents")
    public ResponseEntity<List<OfferDocument>> listDocuments(@PathVariable Long id) {
        return ResponseEntity.ok(offerService.listDocuments(id));
    }

    @GetMapping("/{id}/deliveries")
    public ResponseEntity<List<OfferDelivery>> listDeliveries(@PathVariable Long id) {
        return ResponseEntity.ok(offerService.listDeliveries(id));
    }

    // ===== 入职 =====

    @PostMapping("/{id}/onboarding")
    public ResponseEntity<Onboarding> startOnboarding(@PathVariable Long id) {
        return ResponseEntity.ok(onboardingService.startOnboarding(
                new OnboardingService.StartOnboardingCommand(id, currentUser.requireUserId())));
    }

    @GetMapping("/onboarding/{onboardingId}")
    public ResponseEntity<Onboarding> getOnboarding(@PathVariable Long onboardingId) {
        return ResponseEntity.ok(onboardingService.getOnboarding(onboardingId));
    }

    @PostMapping("/onboarding/{onboardingId}/materials")
    public ResponseEntity<OnboardingMaterial> submitMaterial(
            @PathVariable Long onboardingId, @RequestBody SubmitMaterialRequest req) {
        return ResponseEntity.ok(onboardingService.submitMaterial(new OnboardingService.SubmitMaterialCommand(
                onboardingId, req.materialType(), req.fileName(), req.filePath(),
                req.fileHash(), req.fileSize(), req.mimeType(), currentUser.requireUserId())));
    }

    @PostMapping("/onboarding/materials/{materialId}/verify")
    public ResponseEntity<OnboardingMaterial> verifyMaterial(
            @PathVariable Long materialId, @RequestBody VerifyMaterialRequest req) {
        return ResponseEntity.ok(onboardingService.verifyMaterial(
                materialId, req.verifyStatus(), currentUser.requireUserId(), req.rejectReason()));
    }

    @PostMapping("/onboarding/{onboardingId}/complete")
    public ResponseEntity<Onboarding> completeOnboarding(
            @PathVariable Long onboardingId, @RequestBody CompleteOnboardingRequest req) {
        return ResponseEntity.ok(onboardingService.completeOnboarding(
                onboardingId, req.employeeId(), req.employeeCode(),
                req.actualEntryDate(), currentUser.requireUserId()));
    }

    @PostMapping("/onboarding/{onboardingId}/no-show")
    public ResponseEntity<Onboarding> markNoShow(
            @PathVariable Long onboardingId, @RequestBody RejectRequest req) {
        return ResponseEntity.ok(onboardingService.markNoShow(
                onboardingId, currentUser.requireUserId(), req.reason()));
    }

    @PostMapping("/onboarding/{onboardingId}/cancel")
    public ResponseEntity<Onboarding> cancelOnboarding(
            @PathVariable Long onboardingId, @RequestBody RejectRequest req) {
        return ResponseEntity.ok(onboardingService.cancel(
                onboardingId, currentUser.requireUserId(), req.reason()));
    }

    @GetMapping("/onboarding")
    public ResponseEntity<List<Onboarding>> listOnboarding(@RequestParam(required = false) String status) {
        if (status != null) {
            return ResponseEntity.ok(onboardingService.listByStatus(status));
        }
        return ResponseEntity.ok(List.of());
    }

    @GetMapping("/onboarding/{onboardingId}/materials")
    public ResponseEntity<List<OnboardingMaterial>> listMaterials(@PathVariable Long onboardingId) {
        return ResponseEntity.ok(onboardingService.listMaterials(onboardingId));
    }

    // ===== 请求记录 =====

    public record CreateOfferRequest(
            Long candidatePositionId,
            String positionName,
            BigDecimal salaryBase,
            Integer salaryMonthCount,
            String benefits,
            LocalDate expectedEntryDate,
            Integer probationMonths,
            String workLocation,
            String employmentType) { }

    public record SubmitApprovalRequest(String payload) { }
    public record ApproveRequest(String comment) { }
    public record RejectRequest(String reason) { }
    public record GenerateDocumentRequest(String documentType, String templateVersion) { }
    public record SendOfferRequest(String channel, String recipient, Long documentId) { }

    public record SubmitMaterialRequest(
            String materialType, String fileName, String filePath,
            String fileHash, Long fileSize, String mimeType) { }
    public record VerifyMaterialRequest(String verifyStatus, String rejectReason) { }
    public record CompleteOnboardingRequest(
            Long employeeId, String employeeCode, LocalDate actualEntryDate) { }
}
