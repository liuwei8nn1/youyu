package com.youyu.basics.interfaces.message;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.basics.application.message.dto.MessageIdRequest;
import com.youyu.basics.application.message.dto.MessageReadAllRequest;
import com.youyu.basics.application.message.dto.MyMessagePageRequest;
import com.youyu.basics.application.message.service.MyMessageApplicationService;
import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.domain.message.model.MessageUnreadCount;
import com.youyu.basics.interfaces.message.converter.MessageConverter;
import com.youyu.basics.interfaces.message.vo.MessageDetailVO;
import com.youyu.basics.interfaces.message.vo.MessageVO;
import com.youyu.basics.interfaces.message.vo.UnreadCountVO;
import com.youyu.common.model.Result;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「我的消息」REST 接口（登录即可：B 端员工 / 未来 C 端顾客共用）。
 * <p>
 * 不挂业务权限码：商户员工靠 scope 拿不到平台菜单，若挂 message:view 会导致铃铛读接口 403。
 */
@Tag(name = "我的消息", description = "「我的消息」接口（登录即可：B 端员工 / C 端顾客共用）")
@RestController
@RequestMapping("/my-message")
public class MyMessageController {

    @Resource
    private MyMessageApplicationService myMessageApplicationService;

    /** 我的消息分页（不含正文） */
    @Operation(summary = "我的消息分页（不含正文）")
    @PostMapping("/page")
    @Permission(Permission.LOGIN)
    public Result<Page<MessageVO>> page(ProxyRequest q, @RequestBody MyMessagePageRequest request) {
        Page<Message> page = myMessageApplicationService.myPage(q.getPage(), request);
        return Result.success(page.transform(MessageConverter.INSTANCE::toVO));
    }

    /** 未读数 */
    @Operation(summary = "我的未读消息数")
    @PostMapping("/unread-count")
    @Permission(Permission.LOGIN)
    public Result<UnreadCountVO> unreadCount() {
        MessageUnreadCount count = myMessageApplicationService.unreadCount();
        UnreadCountVO vo = new UnreadCountVO();
        vo.setTotal(count.total());
        vo.setNotice(count.notice());
        vo.setMessage(count.message());
        return Result.success(vo);
    }

    /** 详情（含正文，自动置读） */
    @Operation(summary = "我的消息详情（查看即标记已读）")
    @PostMapping("/detail")
    @Permission(Permission.LOGIN)
    public Result<MessageDetailVO> detail(@RequestBody MessageIdRequest request) {
        Message message = myMessageApplicationService.detail(request.getId());
        return Result.success(MessageConverter.INSTANCE.toDetailVO(message));
    }

    /** 全部已读（可按消息类型限定） */
    @Operation(summary = "全部标记已读")
    @PostMapping("/read-all")
    @Permission(Permission.LOGIN)
    public Result<Void> readAll(@RequestBody MessageReadAllRequest request) {
        myMessageApplicationService.readAll(request);
        return Result.success();
    }
}
