package com.afterdesk.modules.knowledge.api;

import com.afterdesk.modules.knowledge.application.KbService;
import com.afterdesk.modules.knowledge.application.ingest.KbFailureService;
import com.afterdesk.platform.api.Result;
import com.afterdesk.platform.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识库上传接口单测（ticket 03）：Controller 读字节并做「仅 null 兜底 doc.txt」的文件名处理，
 * 然后以「文件名 + 字节数组」调用 application，不再把 MultipartFile 传进 application。
 */
class KbAdminControllerUploadTest {

    private final KbService kbService = Mockito.mock(KbService.class);
    private final KbFailureService failureService = Mockito.mock(KbFailureService.class);
    private final KbAdminController controller = new KbAdminController(kbService, failureService);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void loginAs(long userId) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new LoginUser(userId, "admin", "ADMIN"), null, List.of()));
    }

    @Test
    void uploadWithNullFilenameFallsBackToDocTxt() throws Exception {
        loginAs(7L);
        byte[] bytes = {1, 2, 3};
        MultipartFile file = Mockito.mock(MultipartFile.class);
        when(file.getBytes()).thenReturn(bytes);
        when(file.getOriginalFilename()).thenReturn(null);
        when(kbService.upload(eq("doc.txt"), same(bytes), any(), any(), eq(7L)))
                .thenReturn(new KbService.UploadResult(1L, "标题", false));

        Result<KbService.UploadResult> result = controller.upload(file, "标题", "售后");

        assertThat(result.getCode()).isZero();
        verify(kbService).upload(eq("doc.txt"), same(bytes), eq("标题"), eq("售后"), eq(7L));
    }

    @Test
    void uploadWithEmptyFilenameDoesNotFallback() throws Exception {
        loginAs(8L);
        byte[] bytes = {4, 5};
        MultipartFile file = Mockito.mock(MultipartFile.class);
        when(file.getBytes()).thenReturn(bytes);
        when(file.getOriginalFilename()).thenReturn("");
        when(kbService.upload(eq(""), same(bytes), any(), any(), eq(8L)))
                .thenReturn(new KbService.UploadResult(2L, "标题2", false));

        controller.upload(file, null, null);

        verify(kbService).upload(eq(""), same(bytes), any(), any(), eq(8L));
    }
}
