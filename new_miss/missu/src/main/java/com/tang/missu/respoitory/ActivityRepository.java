package com.tang.missu.respoitory;

import com.tang.missu.model.Activity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ActivityRepository extends JpaRepository<Activity,Long> {
    // 根据名字查活动
    Optional<Activity> findByName(String name);

    // 用于查活动下的优惠券是否过期
    Optional<Activity> findByCouponListId(Long couponId);
}
