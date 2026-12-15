package com.tang.missu.core;

import com.tang.missu.model.User;

import java.util.HashMap;
import java.util.Map;

public class LocalUser {
    // 这里一个User不够，会有多个用户同时访问，需要保存多个User
    // 为何不用Map key:uid,value:user - 用户退出的时候还要管理map，且有线程安全问题
    // 并发请求会互相覆盖，导致 A 请求读到 B 用户或旧值。
    // 解决：使用ThreadLocal
//    private static User user;


    // 每个 HTTP 请求线程，拥有自己的一份 Map，里面存 user 和 scope
    private static ThreadLocal<Map<String,Object>> threadLocal = new ThreadLocal<>();

    // 需要释放线程资源 - set 和 remove 必须成对出现
    // 没有remove，线程池复用线程时会串数据 + 内存泄漏。
    // 在哪里调用clear? - 在请求拦截器中afterCompletion调用
    public static void clear(){
        LocalUser.threadLocal.remove();
    }


    // 设置当前user
    public static void setUser(User user,Integer scope){
//        LocalUser.user = user;
        Map<String,Object> map= new HashMap<>();
        map.put("user",user);
        map.put("scope",scope);
        // 将map放到ThreadLocal中
        LocalUser.threadLocal.set(map);
    }

    // 取用户信息
    public static User getUser(){
        // 从threadLocal中拿到map
        Map<String,Object> map = LocalUser.threadLocal.get();
        // 从map中获取用户信息
        // map.get("user") 的返回类型是 Object，而方法要返回 User，必须强转。
        User user = (User) map.get("user");
        return user;
    }

    // 取scope
    public static Integer getScope(){
        Map<String,Object> map = LocalUser.threadLocal.get();
        Integer scope = (Integer) map.get("scope");
        return scope;
    }
}
