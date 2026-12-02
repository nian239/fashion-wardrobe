package com.example.fashion.support.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.support.service.SupportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class SupportController {

    private final SupportService supportService;

    public SupportController(SupportService supportService) {
        this.supportService = supportService;
    }

    /* ---------- 问大家 ---------- */

    @GetMapping("/api/products/{productId}/questions")
    public R<List<Map<String, Object>>> productQuestions(@PathVariable Long productId) {
        return R.ok(supportService.productQuestions(productId));
    }

    @PostMapping("/api/products/{productId}/questions")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> ask(@PathVariable Long productId,
                                      @RequestBody(required = false) SupportService.QuestionReq req) {
        return R.ok(supportService.ask(UserContext.userId(), productId, req));
    }

    @GetMapping("/api/merchant/questions")
    @RequireAuth(Role.MERCHANT)
    public R<List<Map<String, Object>>> merchantQuestions() {
        return R.ok(supportService.merchantQuestions(UserContext.userId()));
    }

    @PostMapping("/api/merchant/questions/{id}/answer")
    @RequireAuth(Role.MERCHANT)
    public R<Map<String, Object>> answer(@PathVariable Long id,
                                         @RequestBody(required = false) SupportService.AnswerReq req) {
        return R.ok(supportService.answer(UserContext.userId(), id, req));
    }

    /* ---------- 客服工单 ---------- */

    @PostMapping("/api/tickets")
    @RequireAuth(Role.USER)
    public R<Map<String, Object>> createTicket(@RequestBody(required = false) SupportService.TicketReq req) {
        return R.ok(supportService.createTicket(UserContext.userId(), req));
    }

    @GetMapping("/api/tickets")
    @RequireAuth(Role.USER)
    public R<List<Map<String, Object>>> myTickets() {
        return R.ok(supportService.myTickets(UserContext.userId()));
    }

    @GetMapping("/api/merchant/tickets")
    @RequireAuth(Role.MERCHANT)
    public R<List<Map<String, Object>>> merchantTickets(@RequestParam(required = false) String status) {
        return R.ok(supportService.merchantTickets(UserContext.userId(), status));
    }

    @GetMapping("/api/tickets/{id}")
    @RequireAuth
    public R<Map<String, Object>> ticketDetail(@PathVariable Long id) {
        return R.ok(supportService.ticketDetail(UserContext.userId(), UserContext.role(), id));
    }

    @PostMapping("/api/tickets/{id}/reply")
    @RequireAuth
    public R<Map<String, Object>> ticketReply(@PathVariable Long id,
                                              @RequestBody(required = false) SupportService.TicketReplyReq req) {
        return R.ok(supportService.reply(UserContext.userId(), UserContext.role(), id, req));
    }

    @PostMapping("/api/tickets/{id}/close")
    @RequireAuth
    public R<Map<String, Object>> ticketClose(@PathVariable Long id) {
        return R.ok(supportService.close(UserContext.userId(), UserContext.role(), id));
    }
}
