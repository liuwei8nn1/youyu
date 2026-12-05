package com.youyu.basics.interfaces.message;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.basics.application.message.dto.MessageCreateRequest;
import com.youyu.basics.application.message.dto.MessageIdRequest;
import com.youyu.basics.application.message.dto.MessagePageRequest;
import com.youyu.basics.application.message.dto.MessageUpdateRequest;
import com.youyu.basics.application.message.service.MessageApplicationService;
import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.interfaces.message.converter.MessageConverter;
import com.youyu.basics.interfaces.message.vo.MessageDetailVO;
import com.youyu.basics.interfaces.message.vo.MessageVO;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 消息管理 REST 接口（管理端，一期仅平台）。
 * <p>
 * 权限码 {@code message:view / create / update / publish / withdraw / delete}
 * 由平台菜单 scope=1 控制；「我的消息」读取接口见 {@link MyMessageController}。
 */
@Tag(name = "消息管理", description = "消息管理（管理端，一期仅平台）")
@RestController
@RequestMapping("/messages")
public class MessageController {

    @Resource
    private MessageApplicationService messageApplicationService;

    /** 分页查询（含草稿 / 已撤回） */
    @Operation(summary = "分页查询（含草稿 / 已撤回）")
    @PostMapping("/page")
    @Permission(value = "message:view", userType = UserType.STAFF)
    public Result<Page<MessageVO>> page(ProxyRequest q, @RequestBody MessagePageRequest request) {
        Page<Message> page = messageApplicationService.pageQuery(q.getPage(), request);
        return Result.success(page.transform(MessageConverter.INSTANCE::toVO));
    }

    /** 详情（含正文，供编辑回显；不做可见性过滤） */
    @Operation(summary = "消息详情（含正文）")
    @PostMapping("/detail")
    @Permission(value = "message:view", userType = UserType.STAFF)
    public Result<MessageDetailVO> detail(@RequestBody MessageIdRequest request) {
        return Result.success(MessageConverter.INSTANCE.toDetailVO(messageApplicationService.detail(request.getId())));
    }

    /** 创建草稿 */
    @Operation(summary = "创建消息（草稿）")
    @PostMapping("/create")
    @Permission(value = "message:create", userType = UserType.STAFF)
    public Result<Void> create(@RequestBody MessageCreateRequest request) {
        messageApplicationService.create(request);
        return Result.success();
    }

    /** 编辑 */
    @Operation(summary = "更新消息（仅草稿可改）")
    @PostMapping("/update")
    @Permission(value = "message:update", userType = UserType.STAFF)
    public Result<Void> update(@RequestBody MessageUpdateRequest request) {
        messageApplicationService.update(request);
        return Result.success();
    }

    /** 发布 */
    @Operation(summary = "发布消息")
    @PostMapping("/publish")
    @Permission(value = "message:publish", userType = UserType.STAFF)
    public Result<Void> publish(@RequestBody MessageIdRequest request) {
        messageApplicationService.publish(request.getId());
        return Result.success();
    }

    /** 撤回 */
    @Operation(summary = "撤回消息")
    @PostMapping("/withdraw")
    @Permission(value = "message:withdraw", userType = UserType.STAFF)
    public Result<Void> withdraw(@RequestBody MessageIdRequest request) {
        messageApplicationService.withdraw(request.getId());
        return Result.success();
    }

    /** 物理删除（仅草稿） */
    @Operation(summary = "删除消息")
    @PostMapping("/delete")
    @Permission(value = "message:delete", userType = UserType.STAFF)
    public Result<Void> delete(@RequestBody MessageIdRequest request) {
        messageApplicationService.delete(request.getId());
        return Result.success();
    }
}
