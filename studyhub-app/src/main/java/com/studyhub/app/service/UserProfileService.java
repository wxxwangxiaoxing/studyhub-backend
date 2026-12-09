package com.studyhub.app.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.app.dto.growth.PublicProfileVO;
import com.studyhub.app.dto.growth.UpdateProfileRequest;
import com.studyhub.app.util.UrlPolicy;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.model.SysUser;
import com.studyhub.domain.port.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserProfileService {
    private final UserRepository users;
    private final ObjectMapper json;

    public PublicProfileVO get(Long id) {
        return toView(users.findPublicProfile(id).orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND)));
    }

    public List<PublicProfileVO> listConnections(Long id, boolean followers) {
        get(id);
        return users.listPublicConnections(id, followers).stream().map(this::toView).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public PublicProfileVO update(Long id, UpdateProfileRequest request) {
        users.findByIdForUpdate(id).orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND));
        String interests;
        try {
            interests = json.writeValueAsString(request.interests().stream().map(String::strip).distinct().toList());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize profile interests", ex);
        }
        users.updateProfile(SysUser.builder().id(id).displayName(request.displayName().strip())
                .avatar(UrlPolicy.requireWebUrl(request.avatar(), true, "头像地址无效"))
                .title(request.title().strip()).bio(request.bio().strip()).interestsJson(interests).build());
        return get(id);
    }

    private PublicProfileVO toView(UserRepository.PublicProfile profile) {
        List<String> interests = List.of();
        if (profile.interestsJson() != null) {
            try {
                List<String> parsed = json.readValue(profile.interestsJson(), new TypeReference<>() {});
                if (parsed != null) {
                    interests = parsed.stream().filter(java.util.Objects::nonNull).toList();
                }
            } catch (JsonProcessingException ignored) {
                // 旧资料中的无效标签不影响公开资料读取。
            }
        }
        return new PublicProfileVO(profile.id(), profile.username(), profile.displayName(), profile.role(),
                profile.avatar(), profile.title(), profile.bio(), interests, profile.followerCount(), profile.followingCount());
    }
}
