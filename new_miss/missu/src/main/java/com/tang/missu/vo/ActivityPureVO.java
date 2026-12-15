package com.tang.missu.vo;



import com.tang.missu.model.Activity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.beans.BeanUtils;

import java.sql.Timestamp;

// 活动数据精简 - pureVO不需要 couponList
@Getter
@Setter
@NoArgsConstructor
public class ActivityPureVO {
    private Long id;
    private String title;
    private String entranceImg;     //活动入口图片
    private Byte online;
    private String remark;
    private Timestamp startTime;
    private Timestamp endTime;

    //属性拷贝
    public ActivityPureVO(Activity activity) {
        BeanUtils.copyProperties(activity,this);
    }

    public ActivityPureVO(Object object) {
        BeanUtils.copyProperties(object,this);
    }

}
