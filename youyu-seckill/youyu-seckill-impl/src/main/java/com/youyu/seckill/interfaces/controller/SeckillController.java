package com.youyu.seckill.interfaces.controller;

import com.alibaba.csp.sentinel.annotation.SentinelResource;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.UserContextUtils;
import com.youyu.seckill.application.dto.SeckillOrderResponse;
import com.youyu.seckill.application.service.SeckillActivityApplicationService;
import com.youyu.seckill.application.service.SeckillOrderApplicationService;
import com.youyu.seckill.application.dto.SeckillActivityRequest;
import com.youyu.seckill.interfaces.vo.SeckillActivityVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 秒杀接口（对外）
 * <p>
 * 对外入口 {@code /api/seckill/**}（网关 {@code seckill-service} 路由
 * {@code Path=/api/seckill/**} + {@code StripPrefix=2} 剥掉 {@code /api/seckill}）。
 * <p>
 * <b>不写类级 {@code @RequestMapping}</b>：网关已用 {@code /api/seckill} 占掉「服务」层，
 * 再写一遍 {@code /seckill} 会让实际路径变成 {@code /api/seckill/seckill/xxx}（5 层），
 * 与 user/auth 服务的 4 层模型不一致。类级留空后，方法级映射即下游实际路径。
 * <p>
 * 路径约定见 {@code docs/规范/开发规范.md}「接口路径规范」：方法级单段、标识符走参数。
 */
@Slf4j
@RestController
@Permission(Permission.LOGIN)
@RequiredArgsConstructor
public class SeckillController {

    private final SeckillActivityApplicationService activityApplicationService;
    private final SeckillOrderApplicationService seckillOrderService;

    /**
     * 查询所有秒杀活动
     */
    @GetMapping("/list")
    public Result<List<SeckillActivityVO>> listAll() {
        try {
            List<SeckillActivityVO> activities = activityApplicationService.listAll();
            return Result.success(activities);
        } catch (Exception e) {
            log.error("查询秒杀活动列表失败", e);
            return Result.error("查询失败：" + e.getMessage());
        }
    }

    /**
     * 查询秒杀活动详情
     */
    @GetMapping("/detail")
    public Result<SeckillActivityVO> getById(@RequestParam Long id) {
        try {
            if (id == null || id <= 0) {
                return Result.error("活动ID无效");
            }
            SeckillActivityVO activity = activityApplicationService.getById(id);
            if (activity == null) {
                return Result.error("活动不存在");
            }
            return Result.success(activity);
        } catch (Exception e) {
            log.error("查询秒杀活动详情失败，id: {}", id, e);
            return Result.error("查询失败：" + e.getMessage());
        }
    }

    /**
     * 创建秒杀活动
     */
    @Permission(Permission.STAFF)
    @PostMapping("/save")
    public Result<Void> save(@Valid @RequestBody SeckillActivityRequest request) {
        try {
            if (request == null) {
                return Result.error("活动信息不能为空");
            }
            return activityApplicationService.createActivity(request);
        } catch (Exception e) {
            log.error("创建秒杀活动失败", e);
            return Result.error("创建失败：" + e.getMessage());
        }
    }

    /**
     * 更新秒杀活动
     */
    @Permission(Permission.STAFF)
    @PutMapping("/update")
    public Result<Void> update(@Valid @RequestBody SeckillActivityRequest request) {
        try {
            return activityApplicationService.updateActivity(request);
        } catch (Exception e) {
            log.error("更新秒杀活动失败", e);
            return Result.error("更新失败：" + e.getMessage());
        }
    }

    /**
     * 删除秒杀活动
     */
    @Permission(Permission.STAFF)
    @DeleteMapping("/delete")
    public Result<Void> delete(@RequestParam Long id) {
        try {
            // 参数校验
            if (id == null || id <= 0) {
                return Result.error("活动ID无效");
            }

            // 调用应用服务（包含缓存删除和数据库删除）
            return activityApplicationService.deleteActivity(id);
        } catch (Exception e) {
            log.error("删除秒杀活动失败，id: {}", id, e);
            return Result.error("删除失败：" + e.getMessage());
        }
    }

    /**
     * 发起秒杀
     *
     * @param productId 商品ID
     * @param userId    用户ID（从请求头获取）
     * @return 秒杀结果
     */
    @PostMapping("/seckill")
    @SentinelResource(value = "seckill", blockHandler = "seckillBlockHandler")
    public Result<SeckillOrderResponse> seckill(@RequestParam Long productId,
                                                @RequestHeader(UserContextUtils.USER_ID_HEADER) String userId,
                                                @RequestParam(value = "quantity", defaultValue = "1") Integer quantity) {
        try {
            // todo 报错国际化
	        I18N.assertFalse(productId == null || productId <= 0);
            I18N.assertFalse(userId == null || userId.isEmpty());
            I18N.assertFalse(quantity == null || quantity <= 0);
            // 调用应用服务，直接返回Result
            return seckillOrderService.createSeckillOrder(
                    Long.parseLong(userId), productId, quantity);
        } catch (NumberFormatException e) {
            log.warn("用户ID格式错误，userId: {}", userId, e);
            return Result.error("用户ID格式错误");
        } catch (Exception e) {
            log.error("秒杀处理异常，productId: {}, userId: {}", productId, userId, e);
            return Result.error("秒杀失败：" + e.getMessage());
        }
    }

    /**
     * 秒杀接口限流处理
     */
    public Result<SeckillOrderResponse> seckillBlockHandler(Long productId, String userId,
                                                             Integer quantity, BlockException ex) {
        log.warn("秒杀接口被限流，productId: {}, userId: {}", productId, userId);
        return Result.error("系统繁忙，请稍后重试");
    }
}
