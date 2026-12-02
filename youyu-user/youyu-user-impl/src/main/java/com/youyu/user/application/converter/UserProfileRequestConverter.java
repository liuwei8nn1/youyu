package com.youyu.user.application.converter;

import com.youyu.user.application.dto.SaveUserProfileRequest;
import com.youyu.user.domain.command.UpdateProfileCmd;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 用户资料入参 → 领域命令转换器。
 */
@Mapper
public interface UserProfileRequestConverter {

    UserProfileRequestConverter INSTANCE = Mappers.getMapper(UserProfileRequestConverter.class);

    UpdateProfileCmd toUpdateCmd(SaveUserProfileRequest request);
}
