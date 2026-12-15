package com.tang.missu.respoitory;

import com.tang.missu.model.Coupon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Date;
import java.util.List;

public interface CouponRepository extends JpaRepository<Coupon,Long> {
//    List<Coupon> findByCategoryId(Long categoryId);


    /* findByCategory 如果用jpa 会比较复杂命名长，这里采用 原生SQL 查询 */
//    @Query("SELECT c from Coupon c\n" +
//            "join c.categoryList ca\n" +
//            "join Activity a on a.id = c.activityId\n" +
//            "WHERE ca.id = :cid\n" +
//            "AND a.startTime < : now\n" +
//            "AND a.endTime > :now")
//    List<Coupon> findByCategory(Long cid, Date now);

    // 先思考查询至少涉及到几个实体之间的关系：目前是 category 和 coupon,以及中间表coupon_category
    // @Query 中 操作的 是模型 不是 数据库
    // JPQL 写法
    // join c.categoryList 就会自动完成 coupon_category表的关联，不用手动操作中间表、
    // ca 是将c.categoryList 命为别名ca
    // now - 对比活动的起始时间查询，查当前活动是否在有效期

    /* 查分类对应的券 */
    @Query("select c from Coupon c\n" +
            "join c.categoryList ca\n" +
            "join Activity a on a.id = c.activityId\n" +
            "where ca.id = :cid\n" +
            "and a.startTime < :now\n" +
            "and a.endTime > :now")
    List<Coupon> findByCategory(Long cid,Date now);


    /* 获取全场券 */
    @Query("select c from Coupon c \n" +
            "join Activity a on a.id = c.activityId\n" +
            "where c.wholeStore = :isWholeStore\n" +
            "and a.startTime < :now\n" +
            "and a.endTime > :now")
    List<Coupon> findByWholeStore(Boolean isWholeStore,Date now);


    /* 查询用户优惠券 */
    // 涉及到3个模型 User UserCoupon Coupon
    // 查询主体对象是Coupon，所以select from Coupon
    // 查询条件：status = 1；当前用户；未过期；未使用（增强）
    @Query("select  c from Coupon c\n" +
            "join UserCoupon uc\n" +
            "on c.id = uc.couponId\n" +
            "join User u \n" +
            "on u.id = uc.userId\n" +
            "where u.id = :uid\n" +
            "and uc.status = 1\n" +
            "and c.startTime < :now\n" +
            "and c.endTime > :now\n" +
            "and uc.orderId is null")
    List<Coupon> findMyAvailable(Long uid,Date now);

    // 已使用
    @Query("select  c from Coupon c\n" +
            "join UserCoupon uc\n" +
            "on c.id = uc.couponId\n" +
            "join User u \n" +
            "on u.id = uc.userId\n" +
            "where u.id = :uid\n" +
            "and uc.status = 2\n" +
            "and c.startTime < :now\n" +
            "and c.endTime > :now\n" +
            "and uc.orderId is not null")
    List<Coupon> findMyUsed(Long uid,Date now);

    // 已过期
    // status <> 2 ，不等于2，标识不一定可信，所以不用=3用 不等于2
    // 因为过期的状态是主动触发的，不是被动触发的，被动触发（轮询）延迟高
    @Query("select  c from Coupon c\n" +
            "join UserCoupon uc\n" +
            "on c.id = uc.couponId\n" +
            "join User u \n" +
            "on u.id = uc.userId\n" +
            "where u.id = :uid\n" +
            "and uc.status <> 2\n" +
            "and c.endTime < :now\n" +
            "and uc.orderId is null")
    List<Coupon> findMyExpired(Long uid, Date now);

}
