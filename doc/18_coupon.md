# 优惠券
- **活动Activity**是优惠券的基本组织单位
- Activity和Category分类之间是有关系的


- Coupon Model
- Activity Model
- User Coupon 记录一个用户实际消费了哪些优惠券，有实际的业务意义

Activity 和 Coupon之间是 **多对多** 的关系：
一个活动可以有多种优惠券，一个优惠券也可以对应功多种活动
- 所以有第三张表 activity_coupon ,这张表只有对应关系没有实际的业务关系

Coupon和User是 **多对多**的关系
- 中间表 UserCoupon,记录一个用户实际消费了哪些优惠券，有实际的业务意义,需要导入模型




## 优惠券查询
1. 当前商品适用的优惠券
2. 通过活动进入的优惠券列表 - 首页

Activity 和 Coupon 是 **多对多** 的关系，但是可以转化为 **两个一对多**的关系
- Activity 和 Coupon 也是 一对多 的关系
- CouponTemplate 和 Coupon 是 一对多的关系
- 

### 通过活动进入的优惠券列表 /activity/name/{name}/with_coupon
Activity 和 Coupon 是 一对多 的关系

### 多对多关系查询 - 查当前商品可以使用的优惠券
- 根据分类查询所属优惠券- /coupon/by/category/{cid}

但是数据库设计没有将spu和coupon做关联，是把category和coupon做了关联
表明上是求 spu 和 coupon之间的关系，实际上是求 category 和coupon之间的关系


- JPQL查询
JPa查询命名太长，用原生SQL查，@Query("alt+enter"),其中操作的是模型不是数据库
category和coupon是多对多的关系,中间表coupon_category


如果是写sql，将三张表关联
![三张表](./assets/18/category_coupon1.png)
sql关联查询：先用coupon关联中间表再关联category表
![原生sql查表](./assets/18/category_coupon_sql.png)


将写好的sql - 在Ide的右侧DataBase中右键新建 console执行：
![sql_console](./assets/18/sql_console.png)
```sql
select * from coupon
                  join coupon_category
                       on coupon.id = coupon_category.coupon_id
                  join category
                       on coupon_category.category_id = category.id
where category.id = 32
```


### 单表查询 与 联表查询
- JPA 单表查询有优势




## 领取优惠券接口
- 两个参数：userId，couponId（哪个用户领取了哪张优惠券，但是userId不能通过前端显式传递）


### 超权问题
- 显式传递用户id造成

> 显式传递会出现超权问题：如手动修改userId；解决：令牌中有用户uid，从令牌中获取

### LocalUser类的设计
- 在拦截器中setUser - 请求拦截器中 PermissionInterceptor
- 使用的地方getUser

