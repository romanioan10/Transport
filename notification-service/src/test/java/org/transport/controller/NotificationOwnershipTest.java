package org.transport.controller;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.transport.security.JwtAuthenticationFilter.Identity;
import org.transport.exception.NotFoundException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class NotificationOwnershipTest {
    @Test void foreignNotificationIdCannotBeMarkedRead() {
        var jdbc=mock(JdbcTemplate.class);
        var controller=new NotificationController(jdbc);
        var auth=new UsernamePasswordAuthenticationToken(new Identity(17L,"client@example.com","CLIENT"),null);
        UUID foreign=UUID.randomUUID();
        assertThatThrownBy(()->controller.read(foreign,auth)).isInstanceOf(NotFoundException.class);
        verify(jdbc).query(eq("update inbox set is_read=true where id=? and recipient_id=? returning *"),any(RowMapper.class),eq(foreign),eq(17L));
    }
    @Test void inboxIsAlwaysScopedToCurrentRecipient() {
        var jdbc=mock(JdbcTemplate.class);
        var controller=new NotificationController(jdbc);
        var auth=new UsernamePasswordAuthenticationToken(new Identity(22L,"other@example.com","CLIENT"),null);
        assertThat(controller.mine(auth)).isEmpty();
        verify(jdbc).query(eq("select * from inbox where recipient_id=? order by created_at desc"),any(RowMapper.class),eq(22L));
    }
}
