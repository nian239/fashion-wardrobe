package com.example.fashion.common;

/**
 * 分页参数统一规整：page 至少 1 且有上限，size 落在 [1, 100]。
 * <p>
 * 目的：避免 (page-1)*size 整数溢出成负 offset 造成全表扫描 / SQL 错误，
 * 并统一所有列表接口的分页上限。
 */
public final class PageParams {

    /** 页码上限：超过后按最后一页处理 */
    public static final int MAX_PAGE = 10000;
    /** 每页条数上限 */
    public static final int MAX_SIZE = 100;

    private PageParams() {
    }

    public static int page(int page) {
        if (page < 1) {
            return 1;
        }
        return Math.min(page, MAX_PAGE);
    }

    public static int size(int size, int maxSize) {
        int limit = Math.min(Math.max(maxSize, 1), MAX_SIZE);
        if (size < 1) {
            return 1;
        }
        return Math.min(size, limit);
    }

    public static int size(int size) {
        return size(size, MAX_SIZE);
    }

    /** 计算 OFFSET（用 long 计算再收敛，避免 int 溢出） */
    public static int offset(int page, int size) {
        long off = (long) (page(page) - 1) * size(size);
        return (int) Math.min(off, Integer.MAX_VALUE);
    }
}
