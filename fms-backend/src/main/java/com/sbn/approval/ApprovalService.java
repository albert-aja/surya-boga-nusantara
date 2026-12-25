package com.sbn.approval;

import com.sbn.approval.ApprovalDtos.ApprovalRequestResponse;
import com.sbn.approval.ApprovalDtos.ApprovalRequestSummary;
import java.util.List;
import java.util.UUID;

/** Public entry point for shared approval requests used by business modules and approval REST endpoints. */
public interface ApprovalService {

    ApprovalRequestResponse submit(ApprovalSubmitCommand command);

    /** Submits only when the document never had a request: documents submitted before their type joined the engine. */
    void ensurePending(ApprovalSubmitCommand command);

    ApprovalRequestResponse approve(UUID requestId, String note, String via, UUID commandId);

    ApprovalRequestResponse reject(UUID requestId, String reason, String via, UUID commandId);

    ApprovalRequestResponse cancel(UUID requestId, String note);

    /**
     * The owning module cancelled its document: closes any pending request. The module has already checked who may do
     * that and updates the document itself, so no handler runs.
     */
    void withdraw(String docType, UUID docId, String note);

    ApprovalRequestResponse approveByDocument(String docType, UUID docId, String note, String via, UUID commandId);

    ApprovalRequestResponse rejectByDocument(String docType, UUID docId, String reason, String via, UUID commandId);

    void cancelByDocumentIfPending(String docType, UUID docId, String note);

    List<ApprovalRequestSummary> inbox(String docType, UUID factoryId, int limit);

    List<ApprovalRequestSummary> list(String docType, UUID docId, String status, int limit);

    ApprovalRequestResponse get(UUID requestId);
}
