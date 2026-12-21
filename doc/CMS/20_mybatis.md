# 一些修改

## 热重启
- DevTools + IDEA 自动编译

### 1.安装依赖 devtools
```
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-devtools</artifactId>
    <scope>runtime</scope>
    <optional>true</optional>
</dependency>
```

### 2.修改Idea设置
 - setting -> Complier:勾选 Build Project automatically
 （每次保存Idea会自动编译）
 - setting -> Advanced Setting ： Allow auto-make

 > 问题：修改保存的时候，test接口找不到?
 增加编译完成与应用重启之间的等待时间
 ```dev.yml
 spring:
  devtools:
    restart:
      enabled: true
      poll-interval: 2000ms
      quiet-period: 1800ms
 ```

 ### mapper无法被扫描到
 > 加了一层业务包，原来的启动类配置了 MyBatis 的扫描路径：@MapperScan(basePackages = {"io.github.talelin.latticy.mapper"})

 修改启动类的 @MapperScan，增加新的扫描路径：
 ```
 @SpringBootApplication(scanBasePackages = {"io.github.talelin.latticy"})
@MapperScan(basePackages = {
    "io.github.talelin.latticy.mapper",
    "io.github.talelin.latticy.laver.mapper"
})
public class LatticyApplication
 ```

 # Mybatis
 - 继承了JpaRespository里已经内置了一些方法可以进行sql查询，而mybatis需要写sql
 - mybatis写sql有两种方式
 1. 用注解的方式写在方法上
 ```
 // 写注解的方式
 @Select("SELECT * FROM banner")
List<BannerBO> getAllBanners1();
 ```
 2. 写xml文件在resource/mapper下


 ## 写xml
 1. 头固定
 注意namespace要改成指向当前文件

 ```xml
 <?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "http://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="io.github.talelin.latticy.mapper.laver.BannerMapper">
</mapper>
```

2. 数据库字段和model字段的映射
- 注意type要是对应的model路径

```xml
<!-- 数据库和模型字段的映射-->
    <resultMap id="BaseResultMap" type="io.github.talelin.latticy.laver.model.BannerDO">
        <id column="id" jdbcType="INTEGER" property="id"/>
        <result column="name" jdbcType="VARCHAR" property="name"/>
        <result column="title" jdbcType="VARCHAR" property="title"/>
        <result column="description" jdbcType="VARCHAR" property="description"/>
        <result column="img" jdbcType="VARCHAR" property="img"/>
        <result column="create_time" jdbcType="TIMESTAMP" property="createTime"/>
        <result column="update_time" jdbcType="TIMESTAMP" property="updateTime"/>
        <result column="delete_time" jdbcType="TIMESTAMP" property="deleteTime"/>
    </resultMap>
```

3. 查询数据sql - select
- 写sql语句，实现结果和模型的映射

```xml
// 要和mapper里的对应
// id - 就是mapper里的方法名，resultMap结果和模型的映射
<select id="getAllBanners" resultMap="BaseResultMap">
    SELECT *
    FROM banner
</select>
```

> 问题：xml无法被扫描到
- applciation.yml写了mapper扫描的位置(mybatis-plus下的配置)
```
mapper-locations: classpath:mapper/*.xml
```

4. 新增数据SQL - insert

```xml
    <!--parameterType-指定传入数据的类型-->
    <insert id="insertBanner" parameterType="io.github.talelin.latticy.laver.model.BannerDO">
        INSERT INTO banner(name,title)
        /* 插入的是BannerDO中的对应数据 */
        values (
               #{name},
               #{title}
           )
    </insert>
```

> 问题：数据插入到数据库。但是获取返回的主键id报空指针异常
Jpa可以这样获取id,但是mybatis不可以

```
// BannerService
public long insertBanner(){
    BannerDO bannerDO = new BannerDO();
    bannerDO.setName("haha");
    bannerDO.setTitle("哈哈的title");

    bannerMapper.insertBanner(bannerDO);
    return bannerDO.getId();
}
```

- useGeneratedKeys:true/false  获取数据库生成的自增主键
- keyProperty 将主键回填到 bannerDO.id
即获取到主键后映射到 BannerDO的id 属性上

```xml
<insert id="insertBanner"
        parameterType="io.github.talelin.latticy.laver.model.BannerDO"
        useGeneratedKeys="true"
        keyProperty="id">
    INSERT INTO banner(name,title)
    VALUES (#{name}, #{title})
</insert>
```

5. mybatis中用注解写SQL
```java
    // 用注解的方式写SQL 
    // @Select
    // @Insert()
    // @Delete()
    // @Update()
    @Select("SELECT * from banner")
    List<BannerDO> getAllBanners1();
```

## myBatis和jpa的区别
- myBatis是半自动化的，xml里面都需要执行模型和数据库的映射关系，jpa里面已经做好了