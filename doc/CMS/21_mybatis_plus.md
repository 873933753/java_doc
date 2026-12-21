# Mybatis Plus
- 是mybatis的增强

## mapper继承BaseMapper
- 可以不用每个查询都写SQL，BaseMapper中内置一些查询

> 问题：BannerDO需要指定表名，jpa中是@Entity，mybais plus中要用@TableName指定表名
```java
@Getter
@Setter
@TableName("banner") // 指定数据库表名
public class BannerDO {
    private Long id;
    ...
}
```


## Mybatis Plus中分页
- 如果不想在service中写很多简单的查询，继承ServiceImpl
- mybatis plus的分页从1开始，用lin的从0开始

```java
public class BannerService extends ServiceImpl<BannerMapper, BannerDO>
```

- 软删除 ，DO上打上注解 @TableLogic





# banner详情接口
- 该接口同时需要返回bannerItems的数据

> 问题：mybatis如何查banner并返回items信息？
1. 单表查询
先查出banner表的单条，再查banner_items表
```
/* queryWrapper两种方式 */
        // 1. new QueryWrapper
//        QueryWrapper<BannerItemDO> queryWrapper = new QueryWrapper<>();
//        queryWrapper.eq("banner_id",id);


        // 2. 使用 LambdaQueryWrapper(推荐)，这种不用关心数据库的字段是什么banner_id
        // 查banner下的items
        LambdaQueryWrapper<BannerItemDO> lambdaQuery = new LambdaQueryWrapper<>();
        // eq等于 =,nq不等于，like模糊匹配，between范围，isNull为null
        lambdaQuery.eq(BannerItemDO::getBannerId, id);

        List<BannerItemDO> bannerItems = this.bannerItemMapper.selectList(lambdaQuery);
```

2. join 联表查询



# CodeGenerator的使用
- 写一个模块的接口每次需要新建Controller，Mappper，Service,DTO等文件，CodeGenerator可以根据输入的数据库表名生成基本的模板文件


# 删除banner及下面所有items
- 1 对 多的关心

```java
    @Transactional // 事务，防止主表删了从表数据未删除
    public void deleteWithItems(Long id){
        // 删除banner
        BannerDO bannerDO = this.getById(id);
        if (bannerDO == null){
            throw new NotFoundException(20000);
        }
        this.removeById(id);

        // 删除bannerItems - 有2种方式
        // 1. 循环删除-SQL次数101次
        // 2. deletebatch-2次，先查询并提取主键
        // 2. 条件删除-1次，直接根据条件删除
        LambdaQueryWrapper<BannerItemDO> lambdaQuery = new LambdaQueryWrapper<>();
        lambdaQuery.eq(BannerItemDO::getBannerId, id);
        List<BannerItemDO> bannerItems = this.bannerItemMapper.selectList(lambdaQuery);
        bannerItems.forEach(bannerItemDO -> {
            bannerItemMapper.deleteById(bannerItemDO.getId());
        });

        /*// 提取所有bannerItem的主键id
        List<Long> ids = bannerItems.stream()
                .map(BannerItemDO::getId)
                .collect(Collectors.toList());

        // 批量删除
        if (!ids.isEmpty()) {
            this.bannerItemMapper.deleteBatchIds(ids);
        }*/

        // 2.条件删除 - 删除该banner下的所有bannerItem
        /*LambdaQueryWrapper<BannerItemDO> lambdaQuery =
                new LambdaQueryWrapper<>();
        lambdaQuery.eq(BannerItemDO::getBannerId, id);

        bannerItemMapper.delete(lambdaQuery);*/
    }
```



# 图片上传-
- 提交图片到图片资源服务器返回图片url
- 将图片的url和create banner接口一起传到数据库
- 业务服务器有比较存不止图片的url，还可以记录图片大小，md5等（lin_file表存了图片的基本信息，可以自己做图片管理功能）
- 接口：localhost:5000/cms/file

> 如何防止用户上传系统的图片？提取文件特征值（md5）记录下来，跟之前业务服务器记录的md5值比较

`两种文件上传的机制：`
```
// 方式一：前端直接上传，获取 URL 后提交给业务服务器

                   +---------- 返回 URL ------------------+
                   |                                      |
                   |                           +----------+----------+
                   |          +--------------->|   静态资源服务器    |
                   |          |   上传文件     +---------------------+
                   |          |
                   |          |
    +------------+ |          |          +------------------+
    |            |<+----------+          |                  |
    |    前端    |                       |    业务服务器    |
    |            |                       |                  |
    +-----+------+                       +--------+---------+
          |                                       ^
          |                                       |
          +------------- 提交文件 URL ------------+

// 方式二：业务服务器参与文件上传交互（lin-cms 采取这种）
                                               +---------------------+
          +----------------------------------->|                     |
          |             上传文件               |   静态资源服务器    |
          |                                    |                     |
          |                                    +-----+---------+-----+
          |                                          |         ^
          |                                          |         |
          |                                          |         |
          |                                          v         |
    +-----+------+                             +-----+---------+-----+
    |            |                             |                     |
    |    前端    |---------------------------->|     业务服务器      |
    |            |          业务请求           |                     |
    +-----+------+                             +----------+----------+
          ^                                               |
          |                                               |
          +------------------ 返回结果 -------------------+
```








