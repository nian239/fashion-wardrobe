package com.example.fashion.merchant.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.merchant.service.ReportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@RestController
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/api/merchant/reports/funnel")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> funnel(@RequestParam(defaultValue = "7") int days) {
        return R.ok(reportService.funnel(days));
    }

    /** 浏览器直接下载 CSV；Cookie 登录态随同源请求自动带上 */
    @GetMapping(value = "/api/merchant/reports/export", produces = "text/csv;charset=UTF-8")
    @RequireAuth(Role.MERCHANT)
    public void export(@RequestParam String type, HttpServletResponse response) throws IOException {
        byte[] bytes = reportService.export(type);
        String name = URLEncoder.encode("商家报表-" + type, StandardCharsets.UTF_8).replace("+", "%20");
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType(MediaType.parseMediaType("text/csv;charset=UTF-8").toString());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name + ".csv");
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
        response.flushBuffer();
    }
}
