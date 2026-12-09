package com.studyhub.app.controller;

import com.studyhub.app.dto.growth.PublicProfileVO;
import com.studyhub.app.dto.growth.UpdateProfileRequest;
import com.studyhub.app.service.UserProfileService;
import com.studyhub.common.api.Result;
import com.studyhub.common.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserProfileController {
    private final UserProfileService profiles;

    @GetMapping("/{id:[0-9]+}")
    public Result<PublicProfileVO> get(@PathVariable Long id) {
        return Result.ok(profiles.get(id));
    }

    @GetMapping("/{id:[0-9]+}/followers")
    public Result<List<PublicProfileVO>> followers(@PathVariable Long id) {
        return Result.ok(profiles.listConnections(id, true));
    }

    @GetMapping("/{id:[0-9]+}/following")
    public Result<List<PublicProfileVO>> following(@PathVariable Long id) {
        return Result.ok(profiles.listConnections(id, false));
    }

    @PutMapping("/me/profile")
    public Result<PublicProfileVO> update(@AuthenticationPrincipal AuthenticatedUser user,
                                          @Valid @RequestBody UpdateProfileRequest request) {
        return Result.ok(profiles.update(user.getUserId(), request));
    }
}
