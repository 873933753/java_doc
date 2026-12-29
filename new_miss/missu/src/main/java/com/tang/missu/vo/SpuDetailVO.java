package com.tang.missu.vo;

import com.tang.missu.model.Spec;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 完整详情快照，不持有 Hibernate 实体或懒加载集合。 */
@Getter
@Setter
public class SpuDetailVO {
    private Long id;
    private String title;
    private String subtitle;
    private Long categoryId;
    private Long rootCategoryId;
    private Boolean online;
    private String price;
    private Long sketchSpecId;
    private Long defaultSkuId;
    private String img;
    private String discountPrice;
    private String description;
    private String tags;
    private Boolean isTest;
    private String forThemeImg;
    private List<Image> spuImgs;
    private List<DetailImage> spuDetailImgs;
    private List<SkuDetail> skus;

    @Getter
    @Setter
    public static class Image {
        private Long id;
        private String img;
        private Long spuId;
    }

    @Getter
    @Setter
    public static class DetailImage extends Image {
        private Long index;
    }

    @Getter
    @Setter
    public static class SkuDetail {
        private Long id;
        private BigDecimal price;
        private BigDecimal discountPrice;
        private Boolean online;
        private String img;
        private String title;
        private Long spuId;
        private List<Spec> specs;
        private String code;
        private Long stock;
        private Long categoryId;
        private Long rootCategoryId;
        private Map<String, Object> test;
        private List<String> specValueList;
        private BigDecimal actualPrice;
    }
}
