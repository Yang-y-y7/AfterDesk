package com.afterdesk.modules.trade.api;

import com.afterdesk.modules.trade.application.ProductAdminService;
import com.afterdesk.platform.api.Result;
import com.afterdesk.platform.exception.BizException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 商品图上传接口单测（ticket 03）：空文件/超 5MB 必须在读取字节前快速拒绝，
 * 读取字节失败转 409 中文文案，正常上传把字节原样交给 application。
 */
class AdminProductControllerUploadTest {

    private final ProductAdminService service = Mockito.mock(ProductAdminService.class);
    private final AdminProductController controller = new AdminProductController(service);

    @Test
    void emptyFileIsRejectedBeforeReadingBytes() throws Exception {
        MultipartFile file = Mockito.mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(true);

        assertThatThrownBy(() -> controller.image(file))
                .isInstanceOf(BizException.class)
                .hasMessage("请选择图片");

        verify(file, never()).getBytes();
        verify(service, never()).uploadImage(any());
    }

    @Test
    void oversizedFileIsRejectedBeforeReadingBytes() throws Exception {
        MultipartFile file = Mockito.mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(ProductAdminService.MAX_IMAGE + 1);

        assertThatThrownBy(() -> controller.image(file))
                .isInstanceOf(BizException.class)
                .hasMessage("图片不能超过 5MB");

        verify(file, never()).getBytes();
        verify(service, never()).uploadImage(any());
    }

    @Test
    void readFailureIsTranslatedToConflictMessage() throws Exception {
        MultipartFile file = Mockito.mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn(16L);
        when(file.getBytes()).thenThrow(new IOException("disk"));

        assertThatThrownBy(() -> controller.cover(1L, file))
                .isInstanceOf(BizException.class)
                .hasMessage("读取图片失败");

        verify(service, never()).uploadCover(anyLong(), any());
    }

    @Test
    void successfulUploadPassesRawBytesToApplication() throws Exception {
        byte[] bytes = new byte[16];
        MultipartFile file = Mockito.mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getSize()).thenReturn((long) bytes.length);
        when(file.getBytes()).thenReturn(bytes);
        when(service.uploadImage(bytes)).thenReturn("https://oss.example/products/1.png");

        Result<Map<String, String>> result = controller.image(file);

        assertThat(result.getCode()).isZero();
        assertThat(result.getData()).containsEntry("url", "https://oss.example/products/1.png");
        verify(service).uploadImage(bytes);
    }
}
