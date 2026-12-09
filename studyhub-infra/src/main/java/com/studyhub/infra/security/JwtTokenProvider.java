package com.studyhub.infra.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * 双 Token JWT 签发与校验组件（Access Token + Refresh Token）。
 */
@Component
public class JwtTokenProvider {

    public static final String TOKEN_TYPE_ACCESS = "ACCESS";
    public static final String TOKEN_TYPE_REFRESH = "REFRESH";

    private static final String TOKEN_TYPE_ATTACHMENT_DOWNLOAD = "ATTACHMENT_DOWNLOAD";
    private static final String LEGACY_WEAK_SECRET = "change-me-in-production-at-least-32-bytes-long";

    private final JwtProperties properties;
    private final SecretKey secretKey;

    public JwtTokenProvider(JwtProperties properties) {
        this.properties = properties;
        this.secretKey = buildSecretKey(properties.getSecret());
    }

    public IssuedToken generateAccessToken(Long userId,
                                           String username,
                                           Collection<String> roles,
                                           Collection<String> permissions) {
        return generateAccessToken(userId, username, roles, permissions, null);
    }

    public IssuedToken generateAccessToken(Long userId, String username, Collection<String> roles,
                                           Collection<String> permissions, String passwordHash) {
        String jti = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(properties.getAccessExpirationSeconds());

        String token = Jwts.builder()
                .id(jti)
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("roles", roles == null ? Collections.emptyList() : roles)
                .claim("perms", permissions == null ? Collections.emptyList() : permissions)
                .claim("tokenType", TOKEN_TYPE_ACCESS)
                .claim("credentialVersion", credentialVersion(passwordHash))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();

        return new IssuedToken(jti, token, expiresAt);
    }

    public IssuedToken generateRefreshToken(Long userId, String username) {
        String jti = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(properties.getRefreshExpirationSeconds());

        String token = Jwts.builder()
                .id(jti)
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("tokenType", TOKEN_TYPE_REFRESH)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();

        return new IssuedToken(jti, token, expiresAt);
    }

    /** 签发仅可用于读取指定附件的凭证。 */
    public String generateAttachmentDownloadToken(Long userId, String accessTokenId, String attachmentId,
                                                   Instant expiresAt) {
        return generateAttachmentDownloadToken(userId, accessTokenId, attachmentId, expiresAt, null);
    }

    public String generateAttachmentDownloadToken(Long userId, String accessTokenId, String attachmentId,
                                                   Instant expiresAt, String credentialVersion) {
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("tokenType", TOKEN_TYPE_ATTACHMENT_DOWNLOAD)
                .claim("accessTokenId", accessTokenId)
                .claim("attachmentId", attachmentId)
                .claim("credentialVersion", credentialVersion)
                .expiration(Date.from(expiresAt))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    /** 校验下载凭证的签名、有效期、用途和附件绑定。 */
    public AttachmentDownloadToken parseAttachmentDownloadToken(String token, String attachmentId) {
        Claims claims = readClaims(token);
        String accessTokenId = claims.get("accessTokenId", String.class);
        if (!TOKEN_TYPE_ATTACHMENT_DOWNLOAD.equals(claims.get("tokenType", String.class))
                || !attachmentId.equals(claims.get("attachmentId", String.class))
                || accessTokenId == null || accessTokenId.isBlank() || claims.getExpiration() == null) {
            throw new JwtException("无效的下载凭证");
        }
        return new AttachmentDownloadToken(Long.valueOf(claims.getSubject()), accessTokenId,
                claims.get("credentialVersion", String.class));
    }

    public ParsedJwt parseToken(String token) throws JwtException {
        Claims claims = readClaims(token);

        String tokenType = claims.get("tokenType", String.class);
        if (!TOKEN_TYPE_ACCESS.equals(tokenType) && !TOKEN_TYPE_REFRESH.equals(tokenType)) {
            throw new JwtException("不支持的登录令牌类型");
        }
        Long userId = Long.valueOf(claims.getSubject());
        String username = claims.get("username", String.class);
        List<String> roles = toStringList(claims.get("roles"));
        List<String> perms = toStringList(claims.get("perms"));

        return new ParsedJwt(
                claims.getId(),
                userId,
                username,
                tokenType,
                roles,
                perms,
                claims.getIssuedAt().toInstant(),
                claims.getExpiration().toInstant(),
                claims.get("credentialVersion", String.class)
        );
    }

    public boolean matchesCredentialVersion(String version, String passwordHash) {
        return version != null && version.equals(credentialVersion(passwordHash));
    }

    private String credentialVersion(String passwordHash) {
        if (passwordHash == null) {
            return null;
        }
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(secretKey);
            return HexFormat.of().formatHex(mac.doFinal(
                    ("studyhub:credential:" + passwordHash).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot compute credential version", ex);
        }
    }

    private Claims readClaims(String token) {
        return Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private static SecretKey buildSecretKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET 必须配置且不能为空");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32 || LEGACY_WEAK_SECRET.equals(secret)) {
            throw new IllegalStateException("JWT_SECRET 至少需要 32 字节，且不得使用已知弱默认值");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    @SuppressWarnings("unchecked")
    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return Collections.emptyList();
    }

    public record IssuedToken(String jti, String token, Instant expiresAt) {
    }

    public record AttachmentDownloadToken(Long userId, String accessTokenId, String credentialVersion) {
    }

    public record ParsedJwt(
            String jti,
            Long userId,
            String username,
            String tokenType,
            List<String> roles,
            List<String> permissions,
            Instant issuedAt,
            Instant expiresAt,
            String credentialVersion
    ) {
    }
}
