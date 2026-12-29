package com.tang.missu.service;

import com.tang.missu.model.Spu;
import com.tang.missu.vo.SpuDetailVO;
import org.springframework.data.domain.Page;

import java.awt.print.Pageable;
import java.util.List;

public interface SpuService {
    Spu getSpu(Long id);
    SpuDetailVO loadDetail(Long id);
    Page<Spu> getLatestPagingSpu(Integer pageNum,Integer size);
    Page<Spu> getLatestPagingSpuByCategoryId(Long cId,Boolean isRoot,Integer PageNum,Integer size);
}
