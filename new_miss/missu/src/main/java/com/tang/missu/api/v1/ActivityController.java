package com.tang.missu.api.v1;


import com.tang.missu.exception.http.NotFoundException;
import com.tang.missu.model.Activity;
import com.tang.missu.service.ActivityService;
import com.tang.missu.vo.ActivityCouponVO;
import com.tang.missu.vo.ActivityPureVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

@RestController
@RequestMapping("/activity")
public class ActivityController {
    @Autowired
    private ActivityService activityService;

    @GetMapping("/name/{name}")
    public ActivityPureVO getHomeActivity(@PathVariable String name){
        Optional<Activity> activityOptional = activityService.getByName(name);
        activityOptional.orElseThrow(() -> new NotFoundException(40001));
        return new ActivityPureVO(activityOptional.get());
    }

    // 获取活动以及附带优惠券列表
    @GetMapping("/name/{name}/with_coupon")
    public ActivityCouponVO getActivityWithCoupons(@PathVariable String name){
        Optional<Activity> activityOptional = activityService.getByName(name);
        activityOptional.orElseThrow(()-> new NotFoundException(40001));
        return new ActivityCouponVO(activityOptional.get());
    }

}
