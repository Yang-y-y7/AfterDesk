package com.afterdesk.modules.trade.application;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.modules.trade.adapter.persistence.Category;
import com.afterdesk.modules.trade.adapter.persistence.Product;
import com.afterdesk.modules.trade.adapter.mapper.CategoryMapper;
import com.afterdesk.modules.trade.adapter.mapper.ProductMapper;
import com.afterdesk.platform.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 商城只读查询：搜索、详情、类目。读商品走缓存。
 */
@Service
@RequiredArgsConstructor
public class MallService {

    private final ProductMapper productMapper;
    private final com.afterdesk.modules.trade.application.ProductCache productCache;
    private final CategoryMapper categoryMapper;

    /** 关键词 + 类目搜索，只返回上架商品 */
    public List<ProductVO> search(String keyword, Long categoryId) {
        return productMapper.selectList(Wrappers.<Product>lambdaQuery()
                .eq(Product::getStatus, 1)
                .eq(categoryId != null, Product::getCategoryId, categoryId)
                .and(StringUtils.hasText(keyword), w -> w
                        .like(Product::getName, keyword)
                        .or().like(Product::getSubtitle, keyword))
                .orderByAsc(Product::getId)
                .last("limit 60"))
                .stream().map(ProductVO::of).toList();
    }

    /** 商品详情，缓存优先 */
    public ProductVO detail(Long id) {
        Product p = productCache.get(id);
        if (p == null || p.getStatus() == null || p.getStatus() != 1) {
            throw BizException.notFound("商品不存在或已下架");
        }
        return ProductVO.of(p);
    }

    /** 类目列表，按 sort 排序 */
    public List<CategoryVO> categories() {
        return categoryMapper.selectList(Wrappers.<Category>lambdaQuery()
                .eq(Category::getParentId, 0L)
                .orderByAsc(Category::getSort))
                .stream().map(CategoryVO::of).toList();
    }
}