package com.youyu.product.domain.model;

import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.product.api.constant.ProductI18nKey;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Getter
public class Category implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Getter
    private Long id;

    public void setId(Long id) {
        this.id = id;
    }

    /** 所属商户ID，0 表示平台公共分类 */
    private Long merchantId;

    private String categoryName;
    private Long parentId;
    private Integer level;
    private Integer sortOrder;
    private Integer status;
    private final List<Category> children = new ArrayList<>();

    public Category() {
    }

    public void setMerchantId(Long merchantId) {
        this.merchantId = merchantId;
    }

    public static Category createRoot(String categoryName, Integer sortOrder) {
        Category category = new Category();
        category.categoryName = categoryName;
        category.parentId = 0L;
        category.level = 1;
        category.sortOrder = sortOrder != null ? sortOrder : 0;
        category.status = 1;
        return category;
    }

    public static Category createChild(String categoryName, Long parentId,
                                                                      Integer level, Integer sortOrder) {
        if (parentId == null || parentId <= 0) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_PARENT_ID_POSITIVE));
        }
        if (level == null || level <= 1) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_CHILD_LEVEL_MIN));
        }

        Category category = new Category();
        category.categoryName = categoryName;
        category.parentId = parentId;
        category.level = level;
        category.sortOrder = sortOrder != null ? sortOrder : 0;
        category.status = 1;
        return category;
    }

    public static Category restore(Long id, Long merchantId, String categoryName, Long parentId,
                                                                  Integer level, Integer sortOrder, Integer status) {
        Category category = new Category();
        category.id = id;
        category.merchantId = merchantId;
        category.categoryName = categoryName;
        category.parentId = parentId != null ? parentId : 0L;
        category.level = level != null ? level : 1;
        category.sortOrder = sortOrder != null ? sortOrder : 0;
        category.status = status != null ? status : 1;
        return category;
    }

    public void validate() {
        if (categoryName == null || categoryName.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_NAME_REQUIRED));
        }
        if (level == null || level < 1) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_LEVEL_MIN));
        }
        if (sortOrder == null || sortOrder < 0) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_SORT_NON_NEGATIVE));
        }
    }

    public void enable() {
        if (this.status != null && this.status == 1) {
            throw new DomainException(I18N.msg(ProductI18nKey.CATEGORY_ALREADY_ENABLED));
        }
        this.status = 1;
    }

    public void disable() {
        if (this.status != null && this.status == 0) {
            throw new DomainException(I18N.msg(ProductI18nKey.CATEGORY_ALREADY_DISABLED));
        }
        this.status = 0;
    }

    public boolean isEnabled() {
        return this.status != null && this.status == 1;
    }

    public boolean isRoot() {
        return this.parentId != null && this.parentId == 0;
    }

    public void addChild(Category child) {
        if (child == null) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_CHILDREN_EMPTY));
        }
        if (!this.id.equals(child.getParentId())) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_CHILD_PARENT_MISMATCH));
        }
        this.children.add(child);
    }

    public void removeChild(Long childId) {
        if (childId == null) {
            throw new IllegalArgumentException(I18N.msg(ProductI18nKey.CATEGORY_CHILD_ID_REQUIRED));
        }
        this.children.removeIf(child -> child.getId() != null && child.getId().equals(childId));
    }

    public void updateInfo(String categoryName, Integer sortOrder) {
        if (categoryName != null && !categoryName.trim().isEmpty()) {
            this.categoryName = categoryName;
        }
        if (sortOrder != null && sortOrder >= 0) {
            this.sortOrder = sortOrder;
        }
        validate();
    }
}