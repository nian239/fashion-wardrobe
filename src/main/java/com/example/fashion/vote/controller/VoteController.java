package com.example.fashion.vote.controller;

import com.example.fashion.auth.RequireAuth;
import com.example.fashion.auth.Role;
import com.example.fashion.common.R;
import com.example.fashion.common.UserContext;
import com.example.fashion.vote.domain.OptionInput;
import com.example.fashion.vote.service.VoteService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 帮我选投票：USER 权限。游客由拦截器统一返回 40100；商家/管理员返回 40300。
 */
@RestController
@RequestMapping("/api/votes")
@RequireAuth(Role.USER)
public class VoteController {

    private final VoteService voteService;

    public VoteController(VoteService voteService) {
        this.voteService = voteService;
    }

    public record CreateReq(@NotBlank @Size(max = 100) String title,
                            @NotBlank @Size(max = 500) String question,
                            @NotNull @Size(min = 2, max = 3) List<@Valid OptionInput> options) {
    }

    public record BallotReq(@NotNull @Positive Long optionId,
                            @Size(max = 200) String comment) {
    }

    @PostMapping
    public R<Map<String, Object>> create(@Valid @RequestBody CreateReq req) {
        return R.ok(voteService.create(UserContext.userId(), req.title(), req.question(), req.options()));
    }

    @GetMapping("/mine")
    public R<List<Map<String, Object>>> mine() {
        return R.ok(voteService.mine(UserContext.userId()));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        return R.ok(voteService.detail(id, UserContext.userId()));
    }

    @PostMapping("/{id}/ballots")
    public R<Map<String, Object>> ballot(@PathVariable Long id, @Valid @RequestBody BallotReq req) {
        return R.ok(voteService.ballot(UserContext.userId(), id, req.optionId(), req.comment()));
    }

    @PostMapping("/{id}/close")
    public R<Map<String, Object>> close(@PathVariable Long id) {
        return R.ok(Map.of("closed", voteService.close(UserContext.userId(), id)));
    }
}
