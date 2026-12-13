package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiSceneRoute;

import java.util.List;
import java.util.Optional;

/**
 * AI 场景路由仓储（领域层端口）。
 */
public interface AiSceneRouteRepository {

    /**
     * 查询全部场景路由（表很小，整体加载后按 code 索引）。
     * <p>
     * 方法名不能叫 {@code findAll}：仓储基类已有同擦除签名的 {@code findAll()} 返回 DO 列表，
     * 子类再声明一个返回领域模型的同名方法会编译不过。
     */
    List<AiSceneRoute> findAllRoutes();

    /**
     * 按主键查询。
     */
    Optional<AiSceneRoute> findById(Long id);

    /**
     * 场景编码是否已配置（一个场景最多一条路由；排除逻辑删除）。
     */
    boolean existsBySceneCode(String sceneCode);

    /**
     * 引用了某个 provider 的路由（删除 provider 前做占用检查）。
     */
    List<AiSceneRoute> findByProviderCode(String providerCode);

    /**
     * 新建，返回主键。
     */
    Long save(AiSceneRoute route);

    /**
     * 更新（按主键）。
     */
    void update(AiSceneRoute route);

    /**
     * 逻辑删除。
     */
    void removeById(Long id);
}
