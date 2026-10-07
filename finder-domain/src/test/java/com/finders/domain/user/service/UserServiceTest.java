package com.finders.domain.user.service;

import com.finders.domain.user.domain.User;
import com.finders.domain.user.repository.UserRepository;
import com.finders.domain.founditem.service.FoundItemService;
import com.finders.domain.lostitem.service.LostItemService;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class UserServiceTest {
    @Test void myInfoIncludesAuthenticatedUsersIdAndExistingFields() {
        var users = mock(UserRepository.class);
        var found = mock(FoundItemService.class);
        var lost = mock(LostItemService.class);
        var user = mock(User.class);
        when(users.findByEmail("member@example.com")).thenReturn(Optional.of(user));
        when(user.getId()).thenReturn(42L);
        when(user.getEmail()).thenReturn("member@example.com");
        when(user.getName()).thenReturn("테스트 회원");
        when(found.countByUserId(42L)).thenReturn(3);
        when(lost.countByUserId(42L)).thenReturn(2);

        var response = new UserService(users, found, lost).getMyInfo("member@example.com");
        assertThat(response.getId()).isEqualTo(42L);
        assertThat(response.getEmail()).isEqualTo("member@example.com");
        assertThat(response.getName()).isEqualTo("테스트 회원");
        assertThat(response.getFoundItemCount()).isEqualTo(3);
        assertThat(response.getLostItemCount()).isEqualTo(2);
    }
}
