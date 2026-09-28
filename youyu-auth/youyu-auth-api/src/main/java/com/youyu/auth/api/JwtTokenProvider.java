package com.youyu.auth.api;

import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.SecretKey;

import com.youyu.framework.context.UserInfo;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * JWT Token提供者 - 负责Token的生成与验证
 */
@Slf4j
public class JwtTokenProvider {

    private final SecretKey secretKey;
	/**
	 *  获取 Access Token 有效期（秒）
	 */
	@Getter
	private final long accessTokenTtl;  // Access Token 有效期（秒）
	/**
	 *  获取 Refresh Token 有效期（秒）
	 */
	@Getter
	private final long refreshTokenTtl; // Refresh Token 有效期（秒）

    public JwtTokenProvider(String secret, long accessTokenTtl, long refreshTokenTtl) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
    }

    /**
     * 生成 Access Token
     *
     * @param userInfo 用户信息（sid / userId / username / userType / roles / deviceId /
     *                 merchantId / isOwner 会被写入 claims）
     * @return JWT Token字符串
     */
    public String generateAccessToken(UserInfo userInfo) {
        return generateToken(userInfo, accessTokenTtl);
    }

    /**
     * 生成 Refresh Token
     *
     * @param userInfo 用户信息
     * @return JWT Token字符串
     */
    public String generateRefreshToken(UserInfo userInfo) {
        return generateToken(userInfo, refreshTokenTtl);
    }

    /**
     * 生成 Token
     *
     * @param userInfo 用户信息
     * @param ttlSeconds 有效期（秒）
     * @return JWT Token字符串
     */
    private String generateToken(UserInfo userInfo, long ttlSeconds) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(UserInfo.JWT_SID, userInfo.getSid());
        claims.put(UserInfo.JWT_USERID, userInfo.getUserId());
        claims.put(UserInfo.JWT_USERNAME, userInfo.getUsername());
        claims.put(UserInfo.JWT_USERTYPE, userInfo.getUserType());
        claims.put(UserInfo.JWT_ROLES, userInfo.getRoles());
        claims.put(UserInfo.JWT_DEVICEID, userInfo.getDeviceId());
        // 商户维度：null（平台员工）或空值不写入 claim，下游解析为 null 即"不受商户边界约束"
        if (userInfo.getMerchantId() != null) {
            claims.put(UserInfo.JWT_MERCHANTID, userInfo.getMerchantId());
        }
        if (Boolean.TRUE.equals(userInfo.getIsOwner())) {
            claims.put(UserInfo.JWT_ISOWNER, Boolean.TRUE);
        }

        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + ttlSeconds * 1000);

        return Jwts.builder()
                .claims(claims)
                .issuedAt(now)
                .expiration(expiryDate)
                .signWith(secretKey)
                .compact();
    }

    /**
     * 验证并解析Token
     *
     * @param token JWT Token字符串
     * @return Claims对象
     */
    public Claims validateToken(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException e) {
            throw e;
        } catch (Exception e) {
            log.error("JWT Token验证失败: {}", e.getMessage(), e);
            throw new IllegalArgumentException("无效的Token");
        }
    }

    /**
     * 从Token中获取用户ID
     */
    public Long getUserIdFromToken(String token) {
        Claims claims = validateToken(token);
        return claims.get(UserInfo.JWT_USERID, Long.class);
    }

    /**
     * 从Token中获取用户名
     */
    public String getUsernameFromToken(String token) {
        Claims claims = validateToken(token);
        return claims.get(UserInfo.JWT_USERNAME, String.class);
    }

    /**
     * 从Token中获取用户类型
     */
    public String getUserTypeFromToken(String token) {
        Claims claims = validateToken(token);
        return claims.get(UserInfo.JWT_USERTYPE, String.class);
    }

    /**
     * 从Token中获取角色列表
     */
    public String getRolesFromToken(String token) {
        Claims claims = validateToken(token);
        return claims.get(UserInfo.JWT_ROLES, String.class);
    }

    /**
     * 检查Token是否过期
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = validateToken(token);
            return claims.getExpiration().before(new Date());
        } catch (Exception e) {
            return true;
        }
    }

    /**
     * 从Token中获取设备ID
     */
    public Long getDeviceIdFromToken(String token) {
        Claims claims = validateToken(token);
        return claims.get(UserInfo.JWT_DEVICEID, Long.class);
    }

    /**
     * 从 Token claims 还原用户信息
     */
    public UserInfo getUserInfo(Claims claims) {
        return UserInfo.builder()
                .sid(claims.get(UserInfo.JWT_SID, Long.class))
                .userId(claims.get(UserInfo.JWT_USERID, Long.class))
                .userType(claims.get(UserInfo.JWT_USERTYPE, Integer.class))
                .roles(claims.get(UserInfo.JWT_ROLES, String.class))
                .username(claims.get(UserInfo.JWT_USERNAME, String.class))
                .deviceId(claims.get(UserInfo.JWT_DEVICEID, Long.class))
                .merchantId(claims.get(UserInfo.JWT_MERCHANTID, Long.class))
                .isOwner(Boolean.TRUE.equals(claims.get(UserInfo.JWT_ISOWNER, Boolean.class)))
                .build();
    }

}
