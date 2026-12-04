package com.warehouse.notification.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.exception.BusinessException;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class NotificationServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final NotificationService service = new NotificationService(jdbc);
    private final Map<String, Object> notification = Map.of("id", 101L, "recipient_user_id", 9L, "title", "Đơn đã giao");

    @BeforeEach
    void databaseRows() throws Exception {
        when(jdbc.queryForList(startsWith("SELECT id FROM users"), any(Object[].class)))
                .thenReturn(List.of(Map.of("id", 9L)));
        when(jdbc.queryForList(startsWith("SELECT * FROM user_notifications"), any(Object[].class)))
                .thenReturn(List.of(notification));
        when(jdbc.queryForObject(startsWith("SELECT COUNT(*)"), eq(Long.class), any(Object[].class)))
                .thenReturn(21L);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(notification);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong(1)).thenReturn(9L);
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Long>>any(), any(Object[].class)))
                .thenAnswer(invocation -> {
                    RowMapper<Long> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(rs, 0));
                });
    }

    @Test
    void listsOnlyCurrentUsersNotificationsWithCorrectPageOffset() {
        var result = service.list("staff@example.com", false, 1, 10);
        assertEquals(List.of(notification), result.content());
        assertEquals(1, result.page());
        assertEquals(10, result.size());
        assertEquals(21, result.totalElements());
        assertEquals(3, result.totalPages());
        verify(jdbc).queryForObject("SELECT COUNT(*) FROM user_notifications WHERE recipient_user_id=?", Long.class, 9L);
        verify(jdbc).queryForList(startsWith("SELECT * FROM user_notifications"), eq(9L), eq(10), eq(10));
    }

    @Test
    void unreadFilterAppliesToBothCountAndRows() {
        service.list("staff@example.com", true, 0, 10);
        verify(jdbc).queryForObject(contains("AND read_at IS NULL"), eq(Long.class), eq(9L));
        verify(jdbc).queryForList(contains("AND read_at IS NULL"), eq(9L), eq(10), eq(0));
        assertEquals(Map.of("unreadCount", 21L), service.unreadCount("staff@example.com"));
    }

    @Test
    void missingCountProducesZeroPagesAndZeroUnreadCount() {
        when(jdbc.queryForObject(startsWith("SELECT COUNT(*)"), eq(Long.class), any(Object[].class))).thenReturn(null);
        when(jdbc.queryForList(startsWith("SELECT * FROM user_notifications"), any(Object[].class))).thenReturn(List.of());
        var result = service.list("staff@example.com", true, 0, 100);
        assertEquals(0, result.totalElements());
        assertEquals(0, result.totalPages());
        assertTrue(result.content().isEmpty());
        assertEquals(0L, service.unreadCount("staff@example.com").get("unreadCount"));
    }

    @ParameterizedTest
    @CsvSource({"-1,10", "0,0", "0,101"})
    void rejectsInvalidPaginationBeforeQueryingUsers(int page, int size) {
        assertEquals("INVALID_PAGE", assertThrows(BusinessException.class,
                () -> service.list("staff@example.com", false, page, size)).getCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void markReadChecksOwnershipAndKeepsOriginalReadTime() {
        assertEquals(notification, service.markRead(101L, "staff@example.com"));
        verify(jdbc).update(contains("read_at=COALESCE(read_at,?)"), any(LocalDateTime.class), eq(101L), eq(9L));
        verify(jdbc).queryForMap("SELECT * FROM user_notifications WHERE id=?", 101L);
    }

    @Test
    void cannotReadNotificationOwnedByAnotherUserOrMissingNotification() {
        when(jdbc.update(contains("read_at=COALESCE"), any(Object[].class))).thenReturn(0);
        assertEquals("NOTIFICATION_NOT_FOUND", assertThrows(BusinessException.class,
                () -> service.markRead(999L, "staff@example.com")).getCode());
        verify(jdbc).update(contains("AND recipient_user_id=?"), any(LocalDateTime.class), eq(999L), eq(9L));
        verify(jdbc, never()).queryForMap(anyString(), any(Object[].class));
    }

    @Test
    void markAllReadOnlyTouchesCurrentUsersUnreadNotifications() {
        assertEquals(1, service.markAllRead("staff@example.com"));
        verify(jdbc).update(contains("WHERE recipient_user_id=? AND read_at IS NULL"), any(LocalDateTime.class), eq(9L));
    }

    @Test
    void missingAccountCannotListCountOrMarkNotifications() {
        when(jdbc.queryForList(startsWith("SELECT id FROM users"), any(Object[].class))).thenReturn(List.of());
        assertEquals("UNAUTHENTICATED", assertThrows(BusinessException.class,
                () -> service.list("missing@example.com", false, 0, 10)).getCode());
        assertEquals("UNAUTHENTICATED", assertThrows(BusinessException.class,
                () -> service.unreadCount("missing@example.com")).getCode());
        assertEquals("UNAUTHENTICATED", assertThrows(BusinessException.class,
                () -> service.markRead(101L, "missing@example.com")).getCode());
        assertEquals("UNAUTHENTICATED", assertThrows(BusinessException.class,
                () -> service.markAllRead("missing@example.com")).getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void sendsCustomerNotificationToItsAccountAndPreservesReference() {
        service.createForCustomer(4L, "OUTBOUND_DELIVERED", "Đã giao", "OUT-21 đã giao", "OUTBOUND_ORDER", 21L);
        verify(jdbc).query(contains("SELECT user_id FROM customers"), org.mockito.ArgumentMatchers.<RowMapper<Long>>any(), eq(4L));
        verify(jdbc).update(startsWith("INSERT INTO user_notifications"), eq(9L), eq("OUTBOUND_DELIVERED"),
                eq("Đã giao"), eq("OUT-21 đã giao"), eq("OUTBOUND_ORDER"), eq(21L));
    }

    @Test
    void roleNotificationsSelectOnlyActiveAccountsWithRequestedRoles() {
        service.createForRoles(List.of("ADMIN", "WAREHOUSE_STAFF"), "INBOUND", "Có phiếu", "NK-3", "INBOUND_RECEIPT", 3L);
        verify(jdbc).query(eq("SELECT id FROM users WHERE status='ACTIVE' AND role IN (?,?)"),
                org.mockito.ArgumentMatchers.<RowMapper<Long>>any(), eq("ADMIN"), eq("WAREHOUSE_STAFF"));
        verify(jdbc).update(startsWith("INSERT INTO user_notifications"), eq(9L), eq("INBOUND"),
                eq("Có phiếu"), eq("NK-3"), eq("INBOUND_RECEIPT"), eq(3L));
    }

    @Test
    void noNotificationIsCreatedWithoutRecipients() {
        service.createForRoles(null, "TYPE", "Title", "Body", null, null);
        service.createForRoles(List.of(), "TYPE", "Title", "Body", null, null);
        verifyNoInteractions(jdbc);
        doReturn(List.of()).when(jdbc).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Long>>any(), any(Object[].class));
        service.createForCustomer(999L, "TYPE", "Title", "Body", null, null);
        service.createForRoles(List.of("ADMIN"), "TYPE", "Title", "Body", null, null);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
