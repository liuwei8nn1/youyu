package com.youyu.user.application.service;

import com.youyu.auth.api.client.AuthAccountFeignClient;
import com.youyu.auth.api.client.AuthRoleFeignClient;
import com.youyu.auth.api.client.AuthUserRoleFeignClient;
import com.youyu.auth.api.client.UserIdentityFeignClient;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.user.domain.repository.DeptRepository;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.domain.repository.PostRepository;
import com.youyu.user.domain.repository.UserProfileRepository;
import feign.FeignException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantOnboardingServiceTest {

    @AfterEach
    void clearUserContext() {
        UserContextHolder.clear();
    }

    @Test
    void compensatesAndRethrowsOriginalFeignExceptionWhenIdentityCreationFails() {
        MerchantRepository merchantRepository = mock(MerchantRepository.class);
        DeptRepository deptRepository = mock(DeptRepository.class);
        PostRepository postRepository = mock(PostRepository.class);
        EmployeeRepository employeeRepository = mock(EmployeeRepository.class);
        UserProfileRepository userProfileRepository = mock(UserProfileRepository.class);
        UserIdentityFeignClient identityClient = mock(UserIdentityFeignClient.class);
        AuthUserRoleFeignClient userRoleClient = mock(AuthUserRoleFeignClient.class);
        AuthRoleFeignClient roleClient = mock(AuthRoleFeignClient.class);
        AuthAccountFeignClient accountClient = mock(AuthAccountFeignClient.class);

        when(merchantRepository.existsByCode("ACME")).thenReturn(false);
        when(employeeRepository.existsByUsername("owner")).thenReturn(false);
        when(merchantRepository.save(any())).thenReturn(101L);
        when(deptRepository.save(any())).thenReturn(201L);
        when(postRepository.save(any())).thenReturn(301L);
        when(employeeRepository.save(any())).thenReturn(401L);
        when(roleClient.deleteMerchantRoles(101L)).thenReturn(Result.success());

        FeignException remoteFailure = mock(FeignException.class);
        when(identityClient.createUserIdentity(any())).thenThrow(remoteFailure);

        MerchantOnboardingService service = new MerchantOnboardingService();
        ReflectionTestUtils.setField(service, "merchantRepository", merchantRepository);
        ReflectionTestUtils.setField(service, "deptRepository", deptRepository);
        ReflectionTestUtils.setField(service, "postRepository", postRepository);
        ReflectionTestUtils.setField(service, "employeeRepository", employeeRepository);
        ReflectionTestUtils.setField(service, "userProfileRepository", userProfileRepository);
        ReflectionTestUtils.setField(service, "userIdentityFeignClient", identityClient);
        ReflectionTestUtils.setField(service, "authUserRoleFeignClient", userRoleClient);
        ReflectionTestUtils.setField(service, "authRoleFeignClient", roleClient);
        ReflectionTestUtils.setField(service, "authAccountFeignClient", accountClient);
        ReflectionTestUtils.setField(service, "operLogPublisher", mock(OperLogPublisher.class));

        UserContextHolder.setUserInfo(UserInfo.builder()
                .userType(UserType.STAFF.getValue())
                .merchantId(0L)
                .build());

        var request = new com.youyu.user.application.dto.CreateMerchantRequest();
        request.setMerchantName("Acme");
        request.setMerchantCode("ACME");
        request.setOwnerUsername("owner");
        request.setOwnerPassword("StrongPass123!");

        FeignException thrown = assertThrows(FeignException.class,
                () -> service.createMerchant(request));

        assertSame(remoteFailure, thrown);
        verify(roleClient).deleteMerchantRoles(101L);
        verify(userRoleClient, never()).replaceRoles(any());
        verify(accountClient, never()).deleteIdentity(anyLong());
    }
}
