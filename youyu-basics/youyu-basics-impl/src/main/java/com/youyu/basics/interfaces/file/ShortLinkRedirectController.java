package com.youyu.basics.interfaces.file;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;

import com.youyu.basics.application.file.service.FileShortLinkApplicationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.annotation.Resource;

/**
 * 短链跳转端点（对外公开）。
 * <p>
 * 对外地址形态 {@code /f/{code}}：<b>不带签名、长期有效</b>，由浏览器/IM/二维码直接打开。
 * 服务端校验通过后 302 到短期签名地址（本地为 {@code /api/basics/file/download?t=}，
 * 对象存储为预签名 GET），因此「长期可用」和「短期授权」被解耦。
 * <p>
 * <b>为什么要 {@code @PathVariable}</b>：短链的对外形态是产品属性（越短越好、要贴进二维码），
 * 这里用单段路径变量，是项目「路径标识符走 query」约定的一处有意例外；
 * 方法级只有一段，不会出现 {@code /{id}/{action}} 这类多段路径。
 * <p>
 * <b>不要求登录，也不参与网关验签</b>：短码本身就是凭证，安全性由
 * 「随机不可枚举 + 可撤销 + 访问可审计」保证，而不是靠登录态。
 */
@Tag(name = "短链跳转", description = "短链跳转端点（对外公开）")
@RestController
@RequestMapping("/f")
public class ShortLinkRedirectController {

    @Resource
    private FileShortLinkApplicationService fileShortLinkApplicationService;
    /**
     * 跳转到文件的短期访问地址。
     *
     * @param code 短码
     */
    @Operation(summary = "跳转到文件的短期访问地址")
    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable("code") String code) {
        String target = fileShortLinkApplicationService.resolveRedirect(code);
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(target))
                // 短链是可撤销的，不允许中间层长期缓存跳转结果
                .header("Cache-Control", "no-store")
                .build();
    }
}
