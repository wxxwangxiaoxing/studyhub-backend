package com.studyhub.app.dto.growth;

import java.util.List;

public record PublicProfileVO(Long id, String username, String displayName, String role, String avatar,
                              String title, String bio, List<String> interests,
                              long followerCount, long followingCount) {}
