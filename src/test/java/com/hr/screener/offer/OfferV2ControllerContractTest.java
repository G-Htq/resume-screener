package com.hr.screener.offer;

import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

class OfferV2ControllerContractTest {

    @Test
    void requestDtosDoNotAcceptClientControlledAuditIdentity() {
        Set<String> forbidden = Set.of(
                "operatedBy", "createdBy", "approvedBy", "rejectedBy",
                "reviewerId", "verifiedBy", "uploadedBy");
        List<Class<?>> requestTypes = List.of(
                OfferV2Controller.CreateOfferRequest.class,
                OfferV2Controller.SubmitApprovalRequest.class,
                OfferV2Controller.ApproveRequest.class,
                OfferV2Controller.RejectRequest.class,
                OfferV2Controller.GenerateDocumentRequest.class,
                OfferV2Controller.SendOfferRequest.class,
                OfferV2Controller.SubmitMaterialRequest.class,
                OfferV2Controller.VerifyMaterialRequest.class,
                OfferV2Controller.CompleteOnboardingRequest.class);

        List<String> violations = requestTypes.stream()
                .flatMap(type -> Stream.of(type.getRecordComponents())
                        .map(RecordComponent::getName)
                        .filter(forbidden::contains)
                        .map(name -> type.getSimpleName() + "." + name))
                .toList();

        assertTrue(violations.isEmpty(), "客户端仍可伪造审计身份: " + violations);
    }
}
