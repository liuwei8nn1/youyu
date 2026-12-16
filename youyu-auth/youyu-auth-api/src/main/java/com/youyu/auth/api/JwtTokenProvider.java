package com.youyu.auth.api;

import com.youyu.common.constant.BaseI18nKey;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.SecretKey;

import com.youyu.common.context.UserInfo;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import com.youyu.common.exception.AuthFailException;

/**
 * JWT Token提供者 - 负责Token的生成与验证
 */
@Slf4j
public class JwtTokenProvider {

    /** 访问令牌类型 */
    public static final String TOKEN_TYPE_ACCESS = "access";
    /** 刷新令牌类型 */
    public static final String TOKEN_TYPE_REFRESH = "refresh";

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
	/**
	 *  获取会话级 Refresh Token 有效期（秒）
	 *  未勾选"记住登录"时使用
	 */
	@Getter
	private final long sessionRefreshTokenTtl;

    public JwtTokenProvider(String secret, long accessTokenTtl, long refreshTokenTtl) {
        this(secret, accessTokenTtl, refreshTokenTtl, refreshTokenTtl);
    }

    public JwtTokenProvider(String secret, long accessTokenTtl, long refreshTokenTtl, long sessionRefreshTokenTtl) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
        this.sessionRefreshTokenTtl = sessionRefreshTokenTtl;
    }

    /**
     * 生成 Access Token
     *
     * @param userInfo 用户信息（sid / userId / username / userType / roles / deviceId /
     *                 merchantId / isOwner 会被写入 claims）
     * @return JWT Token字符串
     */
    public String generateAccessToken(UserInfo userInfo) {
        return generateToken(userInfo, accessTokenTtl, TOKEN_TYPE_ACCESS);
    }

    /**
     * 生成 Refresh Token
     *
     * @param userInfo 用户信息
     * @param remember 是否"记住登录"：true 用长有效期（{@link #refreshTokenTtl}），
     *                 false 用会话级有效期（{@link #sessionRefreshTokenTtl}）
     * @return JWT Token字符串
     */
    public String generateRefreshToken(UserInfo userInfo, boolean remember) {
        long ttl = remember ? refreshTokenTtl : sessionRefreshTokenTtl;
        return generateToken(userInfo, ttl, TOKEN_TYPE_REFRESH, remember);
    }

    /**
     * 生成 Token
     *
     * @param userInfo 用户信息
     * @param ttlSeconds 有效期（秒）
     * @param tokenType Token 类型：{@link #TOKEN_TYPE_ACCESS} / {@link #TOKEN_TYPE_REFRESH}
     * @return JWT Token字符串
     */
    private String generateToken(UserInfo userInfo, long ttlSeconds, String tokenType) {
        return generateToken(userInfo, ttlSeconds, tokenType, null);
    }

    /**
     * 生成 Token
     *
     * @param userInfo 用户信息
     * @param ttlSeconds 有效期（秒）
     * @param tokenType Token 类型：{@link #TOKEN_TYPE_ACCESS} / {@link #TOKEN_TYPE_REFRESH}
     * @param remember 记住登录标记，仅 refresh token 写入；access token 传 null
     * @return JWT Token字符串
     */
    private String generateToken(UserInfo userInfo, long ttlSeconds, String tokenType, Boolean remember) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(UserInfo.JWT_TOKEN_TYPE, tokenType);
        if (remember != null) {
            claims.put(UserInfo.JWT_REMEMBER, remember);
        }
        claims.put(UserInfo.JWT_SID, userInfo.getSid());
        claims.put(UserInfo.JWT_USERID, userInfo.getUserId());
        claims.put(UserInfo.JWT_USERNAME, userInfo.getUsername());
        claims.put(UserInfo.JWT_USERTYPE, userInfo.getUserType());
        claims.put(UserInfo.JWT_ROLES, userInfo.getRoles());
        claims.put(UserInfo.JWT_ROLE_IDS, userInfo.getRoleIds());
        claims.put(UserInfo.JWT_DEVICEID, userInfo.getDeviceId());
        // 商户维度：0 表示平台，正整数表示具体商户，都会写入 claim；
        // null 表示无商户归属（顾客/系统线程），不写入，下游解析为 null。
        if (userInfo.getMerchantId() != null) {
            claims.put(UserInfo.JWT_MERCHANTID, userInfo.getMerchantId());
        }
        if (Boolean.TRUE.equals(userInfo.getIsOwner())) {
            claims.put(UserInfo.JWT_ISOWNER, Boolean.TRUE);
        }
        // 只写 true：false / null 都不写，避免 Token 体积无谓膨胀（缺省即「不需要改密」）
        if (userInfo.mustChangePassword()) {
            claims.put(UserInfo.JWT_MUST_CHANGE_PASSWORD, Boolean.TRUE);
        }
        // 上次设备校验时间：登录写入，滚动刷新时原样/更新后继续携带
        if (userInfo.getLastVerifiedAt() != null) {
            claims.put(UserInfo.JWT_LAST_VERIFIED_AT, userInfo.getLastVerifiedAt());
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
            // 无效令牌属于认证失败：401 + 401001（不能归成 ClientFault 的 400 参数不合法）
            throw AuthFailException.of(BaseI18nKey.AUTH_TOKEN_INVALID);
        }
    }

    /**
     * 从 Token 中获取类型（access / refresh）。
     *
     * @param claims 已解析的 claims
     * @return Token 类型，缺失时返回 null
     */
    public String getTokenType(Claims claims) {
        return claims.get(UserInfo.JWT_TOKEN_TYPE, String.class);
    }

    /**
     * 是否为访问令牌（业务接口只认 access）。
     */
    public boolean isAccessToken(Claims claims) {
        return TOKEN_TYPE_ACCESS.equals(getTokenType(claims));
    }

    /**
     * 是否为刷新令牌（只有刷新接口认 refresh）。
     */
    public boolean isRefreshToken(Claims claims) {
        return TOKEN_TYPE_REFRESH.equals(getTokenType(claims));
    }

    /**
     * 是否为"记住登录"签发的 Token。
     */
    public boolean isRemember(Claims claims) {
        return Boolean.TRUE.equals(claims.get(UserInfo.JWT_REMEMBER, Boolean.class));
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
                .roleIds(claims.get(UserInfo.JWT_ROLE_IDS, String.class))
                .username(claims.get(UserInfo.JWT_USERNAME, String.class))
                .deviceId(claims.get(UserInfo.JWT_DEVICEID, Long.class))
                .merchantId(claims.get(UserInfo.JWT_MERCHANTID, Long.class))
                .isOwner(Boolean.TRUE.equals(claims.get(UserInfo.JWT_ISOWNER, Boolean.class)))
                .mustChangePassword(Boolean.TRUE.equals(claims.get(UserInfo.JWT_MUST_CHANGE_PASSWORD, Boolean.class)))
                .lastVerifiedAt(claims.get(UserInfo.JWT_LAST_VERIFIED_AT, Long.class))
                .build();
    }

}
