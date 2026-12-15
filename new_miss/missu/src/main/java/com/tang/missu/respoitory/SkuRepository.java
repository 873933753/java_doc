package com.tang.missu.respoitory;

import com.tang.missu.model.Sku;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SkuRepository  extends JpaRepository<Sku, Long> {
    // 用一组id查数据 In
    List<Sku> findAllByIdIn(List<Long> ids);

    // 库存扣减: skuId,要扣减的数量
    // 一条sql解决：查询，判断，更新； 三个操作

    @Modifying// @Query只能查询, 更新的话需要这个注解
    @Query("update Sku s\n" +
            "set s.stock = s.stock - :quantity\n" +
            "where s.id = :sid\n" +
            "and s.stock >= :quantity") // s.stock 要大于等于 当前购买的数量
    int reduceStock(Long sid, Long quantity);


    /*恢复库存*/
    // skuId,要恢复的sku数量
    @Modifying
    @Query("update Sku s\n" +
            "set s.stock = s.stock + :quantity\n" +
            "where s.id = :sid\n")
    int recoverStock(@Param("sid") Long sid,@Param("quantity") Long quantity);
}
