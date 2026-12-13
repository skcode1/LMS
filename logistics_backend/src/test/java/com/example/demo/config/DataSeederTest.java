package com.example.demo.config;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DataSeederTest {

    @Test
    void seedsDefaultUsersWhenRepositoryIsEmpty() {
        UserRepository repo = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(repo.count()).thenReturn(0L);
        when(encoder.encode(anyString())).thenAnswer(inv -> "bcrypt:" + inv.getArgument(0));

        DataSeeder seeder = new DataSeeder(
                repo, encoder, "admin@virex.com", "admin123", "operator@virex.com", "operator123");
        seeder.run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(repo, times(2)).save(captor.capture());

        User admin = captor.getAllValues().get(0);
        User operator = captor.getAllValues().get(1);
        assertEquals("admin@virex.com", admin.getEmail());
        assertEquals(User.Role.ADMIN, admin.getRole());
        assertEquals("bcrypt:admin123", admin.getPassword());
        assertTrue(admin.isMustChangePassword());
        assertEquals("operator@virex.com", operator.getEmail());
        assertEquals(User.Role.OPERATOR, operator.getRole());
        assertEquals("bcrypt:operator123", operator.getPassword());
        assertTrue(operator.isMustChangePassword());
    }

    @Test
    void skipsSeedingWhenUsersAlreadyExist() {
        UserRepository repo = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(repo.count()).thenReturn(2L);

        DataSeeder seeder = new DataSeeder(
                repo, encoder, "admin@virex.com", "admin123", "operator@virex.com", "operator123");
        seeder.run();

        verify(repo, never()).save(any());
    }

    @Test
    void skipsSeedingWhenCredentialsAreBlank() {
        UserRepository repo = mock(UserRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        when(repo.count()).thenReturn(0L);

        DataSeeder seeder = new DataSeeder(repo, encoder, "admin@virex.com", " ", "", "op-pass");
        seeder.run();

        verify(repo, never()).save(any());
    }
}
