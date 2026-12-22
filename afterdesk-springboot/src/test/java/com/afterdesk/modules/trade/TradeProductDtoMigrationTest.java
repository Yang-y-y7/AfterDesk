package com.afterdesk.modules.trade;

import com.afterdesk.modules.trade.adapter.mapper.CategoryMapper;
import com.afterdesk.modules.trade.adapter.mapper.ProductMapper;
import com.afterdesk.modules.trade.adapter.persistence.Category;
import com.afterdesk.modules.trade.adapter.persistence.Product;
import com.afterdesk.modules.trade.api.AdminProductController;
import com.afterdesk.modules.trade.api.CategoryResponse;
import com.afterdesk.modules.trade.api.ProductResponse;
import com.afterdesk.modules.trade.application.MallService;
import com.afterdesk.modules.trade.application.ProductAdminService;
import com.afterdesk.modules.trade.application.ProductCache;
import com.afterdesk.modules.trade.application.TradeAssembler;
import com.afterdesk.platform.api.PageResult;
import com.afterdesk.platform.api.Result;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * trade 商品/分类 DTO 迁 api（票 07a）：实体映射逐字段对齐；
 * 管理端商品分页直接返回 ProductResponse 分页；商城只读服务返回新响应类型。
 */
class TradeProductDtoMigrationTest {

    @Test
    void assemblerMapsProductAndCategoryEntities() {
        Product product = new Product();
        product.setId(1L);
        product.setCategoryId(2L);
        product.setName("行李箱");
        product.setSubtitle("20寸登机箱");
        product.setDescription("抗压材质");
        product.setCoverUrl("https://oss/cover.jpg");
        product.setGallery("[\"https://oss/1.jpg\"]");
        product.setPrice(new BigDecimal("299.00"));
        product.setOriginalPrice(new BigDecimal("399.00"));
        product.setStock(10);
        product.setReturnDays(7);
        product.setStatus(1);
        product.setDeleted(0);

        ProductResponse pr = TradeAssembler.product(product);

        assertThat(pr.getId()).isEqualTo(1L);
        assertThat(pr.getCategoryId()).isEqualTo(2L);
        assertThat(pr.getName()).isEqualTo("行李箱");
        assertThat(pr.getSubtitle()).isEqualTo("20寸登机箱");
        assertThat(pr.getDescription()).isEqualTo("抗压材质");
        assertThat(pr.getCoverUrl()).isEqualTo("https://oss/cover.jpg");
        assertThat(pr.getGallery()).isEqualTo("[\"https://oss/1.jpg\"]");
        assertThat(pr.getPrice()).isEqualByComparingTo("299.00");
        assertThat(pr.getOriginalPrice()).isEqualByComparingTo("399.00");
        assertThat(pr.getStock()).isEqualTo(10);
        assertThat(pr.getReturnDays()).isEqualTo(7);
        assertThat(pr.getStatus()).isEqualTo(1);
        assertThat(pr.getDeleted()).isZero();

        Category category = new Category();
        category.setId(2L);
        category.setName("箱包");
        category.setParentId(0L);
        category.setSort(1);
        category.setDeleted(0);

        CategoryResponse cr = TradeAssembler.category(category);

        assertThat(cr.getId()).isEqualTo(2L);
        assertThat(cr.getName()).isEqualTo("箱包");
        assertThat(cr.getParentId()).isZero();
        assertThat(cr.getSort()).isEqualTo(1);
        assertThat(cr.getDeleted()).isZero();
    }

    @Test
    void adminProductListReturnsResponsePageWithoutEntityMapping() {
        ProductAdminService service = Mockito.mock(ProductAdminService.class);
        AdminProductController controller = new AdminProductController(service);
        ProductResponse response = ProductResponse.builder()
                .id(1L).name("行李箱").status(1).build();
        Page<ProductResponse> page = new Page<>(1, 20);
        page.setTotal(1);
        page.setRecords(List.of(response));
        when(service.list(null, 1, 20)).thenReturn(page);

        Result<PageResult<ProductResponse>> result = controller.list(null, 1, 20);

        assertThat(result.getCode()).isZero();
        assertThat(result.getData().total()).isEqualTo(1);
        assertThat(result.getData().records()).containsExactly(response);
    }

    @Test
    void mallServiceReturnsProductAndCategoryResponses() {
        ProductMapper productMapper = Mockito.mock(ProductMapper.class);
        CategoryMapper categoryMapper = Mockito.mock(CategoryMapper.class);
        ProductCache cache = Mockito.mock(ProductCache.class);
        MallService mallService = new MallService(productMapper, cache, categoryMapper);

        Product product = new Product();
        product.setId(1L);
        product.setName("行李箱");
        product.setStatus(1);
        when(cache.get(1L)).thenReturn(product);

        ProductResponse detail = mallService.detail(1L);

        assertThat(detail.getId()).isEqualTo(1L);
        assertThat(detail.getName()).isEqualTo("行李箱");

        Category category = new Category();
        category.setId(2L);
        category.setName("箱包");
        when(categoryMapper.selectList(any())).thenReturn(List.of(category));

        List<CategoryResponse> categories = mallService.categories();

        assertThat(categories).extracting(CategoryResponse::getName).containsExactly("箱包");
    }
}
