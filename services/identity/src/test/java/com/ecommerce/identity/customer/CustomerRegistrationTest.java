package com.ecommerce.identity.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.ui.ExtendedModelMap;

import com.ecommerce.identity.admin.application.exception.AdministratorException;

class CustomerRegistrationTest {
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final CustomerRegistrationRepository accounts = mock(CustomerRegistrationRepository.class);
    private final CustomerRegistrationService service = new CustomerRegistrationService(encoder, accounts);

    @Test
    void validatesBeforeHashingAndCountsDisplayCodePointsAndPasswordBytes() {
        assertInvalid("a".repeat(191), "name", "a".repeat(12));
        assertInvalid(" ", "name", "a".repeat(12));
        assertInvalid("user", "  ", "a".repeat(12));
        assertInvalid("user", "🌱".repeat(101), "a".repeat(12));
        assertInvalid("user", "name", "a".repeat(11));
        assertInvalid("user", "name", "à".repeat(36) + "a");
        verifyNoInteractions(encoder, accounts);
        service.register("user", "🌱".repeat(100), "à".repeat(36));
        verify(encoder).encode("à".repeat(36));
    }

    private void assertInvalid(String username, String displayName, String password) {
        assertThatThrownBy(() -> service.register(username, displayName, password))
                .isInstanceOf(AdministratorException.class);
    }

    @Test
    void fifthHashImmediatelyReturns429() throws Exception {
        var started = new CountDownLatch(4);
        var release = new CountDownLatch(1);
        when(encoder.encode("password-123")).thenAnswer(call -> {
            started.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new AssertionError("hash queued");
            return "hash";
        });
        try (var executor = Executors.newFixedThreadPool(4)) {
            try {
                for (int i = 0; i < 4; i++) executor.submit(() -> service.register("user", null, "password-123"));
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                var authorization = mock(StorefrontAuthorization.class);
                var request = new MockHttpServletRequest();
                var response = new MockHttpServletResponse();
                when(authorization.pending(request, response)).thenReturn(true);
                request.addParameter("username", "test");
                request.addParameter("password", "password-123");
                new CustomerRegistrationController(authorization, service)
                        .register(request, response, new ExtendedModelMap());
                assertThat(response.getStatus()).isEqualTo(429);
            } finally {
                release.countDown();
            }
        }
        verify(accounts, times(4)).insert("user", "user", "hash");
    }
}
