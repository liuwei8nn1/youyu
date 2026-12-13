package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiSceneRouteConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiSceneRouteDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiSceneRouteMapper;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * AI 场景路由仓储实现。
 */
@Repository
public class AiSceneRouteRepositoryImpl
        extends BaseRepositoryImpl<AiSceneRouteDO, AiSceneRouteMapper, Long>
        implements AiSceneRouteRepository {

    @Override
    public List<AiSceneRoute> findAllRoutes() {
        return CollectionUtil.toList(selectList(null), AiSceneRouteConverter::toModel);
    }

    @Override
    public Optional<AiSceneRoute> findById(Long id) {
        return Optional.ofNullable(AiSceneRouteConverter.toModel(get(id)));
    }

    @Override
    public boolean existsBySceneCode(String sceneCode) {
        return exists(AiSceneRouteDO.SCENE_CODE, sceneCode);
    }

    @Override
    public List<AiSceneRoute> findByProviderCode(String providerCode) {
        return CollectionUtil.toList(
                selectList(new SmartQueryWrapper<AiSceneRouteDO>()
                        .eq(AiSceneRouteDO.PROVIDER_CODE, providerCode)),
                AiSceneRouteConverter::toModel);
    }

    @Override
    public Long save(AiSceneRoute route) {
        AiSceneRouteDO routeDO = AiSceneRouteConverter.toDO(route);
        super.save(routeDO);
        return routeDO.getId();
    }

    @Override
    public void update(AiSceneRoute route) {
        super.update(AiSceneRouteConverter.toDO(route));
    }

    @Override
    public void removeById(Long id) {
        deleteById(id);
    }
}
