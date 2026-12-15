package com.tang.missu.service;

import lombok.Getter;
import lombok.Setter;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.stereotype.Component;

@Component
@Setter
@Getter
//@Scope("prototype") // 打上注解，springboot会默认将对象以多例的方式注入
@Scope(value = "prototype",proxyMode = ScopedProxyMode.TARGET_CLASS)
public class TestService {
    private String name = "hanber";
}
