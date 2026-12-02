package com.example.fashion.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口鉴权声明：
 * 不写 value 表示仅需登录；写了 value 表示必须命中其中之一角色。
 * 未标注的接口默认允许匿名/游客访问。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireAuth {

    Role[] value() default {};
}
