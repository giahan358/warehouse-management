package com.warehouse.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

class InboundReceiptDraftServiceTest {
    private static final String USER_QUERY = "SELECT id FROM users WHERE LOWER(email)=LOWER(?)";
    private static final String CUSTOMER_QUERY = "SELECT id FROM customers WHERE user_id=?";
    private static final String OWN_DRAFT_QUERY =
            "SELECT * FROM inbound_receipt_drafts WHERE id=? AND created_by=? AND status='DRAFT'";
    private static final String DRAFT_BY_ID_QUERY = "SELECT * FROM inbound_receipt_drafts WHERE id=?";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ObjectMapper mapper = mock(ObjectMapper.class);
    private final InboundReceiptDraftService service = new InboundReceiptDraftService(jdbc, mapper);

    @Test
    void customerCreatesAndListsDraftsWithinTheirProfile() throws Exception {
        Map<String, Object> payload = Map.of("title", "Incoming stock");
        Map<String, Object> draft = draft(77L, 5L);
        stubUser("owner@example.com", 7L);
        stubCustomer(7L, 5L);
        when(mapper.writeValueAsString(payload)).thenReturn("{\"title\":\"Incoming stock\"}");
        when(jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class)).thenReturn(77L);
        when(jdbc.queryForList(eq(DRAFT_BY_ID_QUERY), any(Object[].class))).thenReturn(List.of(draft));
        when(jdbc.queryForList(
                        eq("SELECT d.id,d.customer_id,d.status,d.payload_json,d.created_at,d.updated_at FROM inbound_receipt_drafts d WHERE d.created_by=? AND d.status='DRAFT' ORDER BY d.created_at DESC,d.id DESC"),
                        any(Object[].class)))
                .thenReturn(List.of(draft));

        assertEquals(draft, service.create("owner@example.com", "CUSTOMER", payload));
        assertEquals(List.of(draft), service.list("owner@example.com", "CUSTOMER"));
        verify(jdbc).update(
                eq("INSERT INTO inbound_receipt_drafts(created_by,customer_id,payload_json) VALUES(?,?,?)"),
                eq(7L),
                eq(5L),
                eq("{\"title\":\"Incoming stock\"}"));
    }

    @Test
    void adminCanReassignDraftAndCustomerCanGetDeleteAndSubmitOwnDraft() throws Exception {
        Map<String, Object> original = draft(9L, 5L);
        Map<String, Object> updatePayload = Map.of("customerId", 6L, "title", "Updated");
        stubUser("admin@example.com", 2L);
        stubOwnDraft(9L, 2L, original);
        when(mapper.writeValueAsString(updatePayload)).thenReturn("{\"title\":\"Updated\"}");
        when(jdbc.queryForList(
                        eq("SELECT d.id,d.customer_id,d.status,d.payload_json,d.created_at,d.updated_at FROM inbound_receipt_drafts d WHERE d.created_by=? AND d.status='DRAFT' ORDER BY d.created_at DESC,d.id DESC"),
                        aryEq(new Object[] {2L})))
                .thenReturn(List.of(original));

        assertEquals(
                original,
                service.update(9L, "admin@example.com", "ADMIN", updatePayload));
        assertEquals(List.of(original), service.list("admin@example.com", "ADMIN"));
        verify(jdbc).update(
                eq("UPDATE inbound_receipt_drafts SET customer_id=?,payload_json=? WHERE id=?"),
                eq(6L),
                eq("{\"title\":\"Updated\"}"),
                eq(9L));

        stubUser("owner@example.com", 7L);
        stubCustomer(7L, 5L);
        stubOwnDraft(9L, 7L, original);

        assertEquals(original, service.get(9L, "owner@example.com", "CUSTOMER"));
        service.delete(9L, "owner@example.com", "CUSTOMER");
        service.submitted(9L, "owner@example.com", "CUSTOMER", 100L);
        service.list("owner@example.com", "CUSTOMER");

        verify(jdbc).update("DELETE FROM inbound_receipt_drafts WHERE id=?", 9L);
        verify(jdbc).update(
                "UPDATE inbound_receipt_drafts SET status='SUBMITTED',submitted_receipt_id=? WHERE id=?",
                100L,
                9L);
    }

    @Test
    void adminCreateRequiresCustomerAndDraftOperationsEnforceIdentityAndOwnership() throws Exception {
        Map<String, Object> noCustomer = Map.of("title", "Missing customer");
        stubUser("admin@example.com", 2L);
        BusinessException customerRequired = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", "ADMIN", noCustomer));
        assertEquals("CUSTOMER_REQUIRED", customerRequired.getCode());

        when(jdbc.queryForList(eq(USER_QUERY), aryEq(new Object[] {"deleted@example.com"})))
                .thenReturn(List.of());
        BusinessException missingUser = assertThrows(
                BusinessException.class,
                () -> service.get(1L, "deleted@example.com", "ADMIN"));
        assertEquals("UNAUTHENTICATED", missingUser.getCode());

        stubUser("owner@example.com", 7L);
        stubCustomer(7L, 5L);
        when(jdbc.queryForList(eq(OWN_DRAFT_QUERY), any(Object[].class))).thenReturn(List.of());
        BusinessException missingDraft = assertThrows(
                BusinessException.class,
                () -> service.get(404L, "owner@example.com", "CUSTOMER"));
        assertEquals("INBOUND_DRAFT_NOT_FOUND", missingDraft.getCode());

        when(jdbc.queryForList(eq(OWN_DRAFT_QUERY), any(Object[].class)))
                .thenReturn(List.of(draft(8L, 6L)));
        BusinessException forbidden = assertThrows(
                BusinessException.class,
                () -> service.get(8L, "owner@example.com", "CUSTOMER"));
        assertEquals("DRAFT_ACCESS_DENIED", forbidden.getCode());
    }

    @Test
    void customerProfileAndSerializationFailuresAreReported() throws Exception {
        Map<String, Object> payload = Map.of("title", "Draft");
        stubUser("owner@example.com", 7L);
        when(jdbc.queryForList(eq(CUSTOMER_QUERY), aryEq(new Object[] {7L}))).thenReturn(List.of());
        BusinessException missingProfile = assertThrows(
                BusinessException.class,
                () -> service.create("owner@example.com", "CUSTOMER", payload));
        assertEquals("CUSTOMER_PROFILE_NOT_FOUND", missingProfile.getCode());

        stubUser("admin@example.com", 2L);
        Map<String, Object> invalidPayload = Map.of("customerId", 5L, "title", "Draft");
        when(mapper.writeValueAsString(invalidPayload))
                .thenThrow(new IllegalStateException("serialization error"));
        BusinessException invalidDraft = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", "ADMIN", invalidPayload));
        assertEquals("INVALID_DRAFT", invalidDraft.getCode());
    }

    private void stubUser(String email, long userId) {
        when(jdbc.queryForList(eq(USER_QUERY), aryEq(new Object[] {email})))
                .thenReturn(List.of(Map.of("id", userId)));
    }

    private void stubCustomer(long userId, long customerId) {
        when(jdbc.queryForList(eq(CUSTOMER_QUERY), aryEq(new Object[] {userId})))
                .thenReturn(List.of(Map.of("id", customerId)));
    }

    private void stubOwnDraft(long id, long userId, Map<String, Object> draft) {
        when(jdbc.queryForList(eq(OWN_DRAFT_QUERY), aryEq(new Object[] {id, userId})))
                .thenReturn(List.of(draft));
    }

    private Map<String, Object> draft(long id, long customerId) {
        return Map.of("id", id, "customer_id", customerId, "status", "DRAFT", "payload_json", "{}");
    }
}
