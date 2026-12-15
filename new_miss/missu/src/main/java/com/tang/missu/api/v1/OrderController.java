package com.tang.missu.api.v1;


import com.tang.missu.bo.PageCounter;
import com.tang.missu.core.LocalUser;
import com.tang.missu.core.interceptors.ScopeLevel;
import com.tang.missu.dto.OrderDTO;
import com.tang.missu.exception.http.NotFoundException;
import com.tang.missu.logic.OrderChecker;
import com.tang.missu.model.Order;
import com.tang.missu.service.OrderService;
import com.tang.missu.utils.CommonUtil;
import com.tang.missu.vo.OrderIdVO;
import com.tang.missu.vo.OrderPureVO;
import com.tang.missu.vo.OrderSimplifyVO;
import com.tang.missu.vo.PagingDozer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;

@RestController
@RequestMapping("order")
@Validated
public class OrderController {

    @Autowired
    private OrderService orderService;

    @Value("${missu.order.pay-time-limit}")
    private Long payTimeLimit;

    /*提交订单*/
    @ScopeLevel()
    @PostMapping("")
    public OrderIdVO placeOrder(@RequestBody OrderDTO orderDTO){
        Long uid = LocalUser.getUser().getId();
        // 订单校验 - 返回OrderChecker数据
        OrderChecker orderChecker = orderService.isOk(uid,orderDTO);
        // 下单逻辑 - 返回订单号给前端
        Long oid = orderService.placeOrder(uid,orderDTO,orderChecker);
        return new OrderIdVO(oid);
    }


    /* 查询订单-未支付 */
    @ScopeLevel
    @GetMapping("/status/unpaid")
    public PagingDozer getUnpaid(@RequestParam(defaultValue = "0") Integer start,@RequestParam(defaultValue = "10") Integer count){
        PageCounter page = CommonUtil.convertToPageParameter(start,count);
        Page<Order> orderPage = this.orderService.getUnpaid(page.getPage(),page.getSize());
        PagingDozer pagingDozer = new PagingDozer<>(orderPage, OrderSimplifyVO.class);
        // OrderSimplifyVO中的period需要单独赋值，因为不是从数据库读的，是配置文件
        pagingDozer.getItems()
                .forEach(o -> ((OrderSimplifyVO)o).setPeriod(this.payTimeLimit));
        return pagingDozer;
    }


    /* 查询订单-其他状态的订单 */
    @GetMapping("/by/status/{status}")
    @ScopeLevel
    public PagingDozer getByStatus(@PathVariable int status,
                                   @RequestParam(defaultValue = "0") Integer start,
                                   @RequestParam(defaultValue = "10") Integer count){
        PageCounter page = CommonUtil.convertToPageParameter(start, count);
        Page<Order> orderPage = this.orderService.getByStatus(status,page.getPage(),page.getSize());
        PagingDozer pagingDozer = new PagingDozer<>(orderPage, OrderSimplifyVO.class);
        // OrderSimplifyVO中的period需要单独赋值，因为不是从数据库读的，是配置文件
        pagingDozer.getItems()
                .forEach(o -> ((OrderSimplifyVO)o).setPeriod(this.payTimeLimit));
        return pagingDozer;
    }


    /* 订单详情 */
    @GetMapping("/detail/{oid}")
    @ScopeLevel
    public OrderPureVO getOrderDetail(@PathVariable Long oid){
        Optional<Order> orderOptional = this.orderService.getOrderDetail(oid);
        return orderOptional.map((o) -> new OrderPureVO(o ,payTimeLimit))
                .orElseThrow(() -> new NotFoundException(50009));
    }
}
