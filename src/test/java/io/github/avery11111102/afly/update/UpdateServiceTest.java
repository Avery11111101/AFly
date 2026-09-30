package io.github.avery11111102.afly.update;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UpdateServiceTest {

    @Test
    @DisplayName("測試語意化版本比對 (SemVer comparison)")
    void testIsNewerVersion() {
        // 基本三段版本號比對
        assertTrue(UpdateService.isNewerVersion("1.5.0", "1.6.0"));
        assertTrue(UpdateService.isNewerVersion("1.5.9", "1.6.0"));
        assertTrue(UpdateService.isNewerVersion("v1.5.0", "v1.6.0"));
        assertTrue(UpdateService.isNewerVersion("1.5.0", "2.0.0"));
        assertFalse(UpdateService.isNewerVersion("1.6.0", "1.5.0"));
        assertFalse(UpdateService.isNewerVersion("1.6.0", "1.6.0"));
        assertFalse(UpdateService.isNewerVersion("v1.6.0", "1.6.0"));

        // 正式版 vs 測試版（相同核心版號時，正式版 > 測試版）
        assertTrue(UpdateService.isNewerVersion("1.6.0-beta1", "1.6.0"));
        assertTrue(UpdateService.isNewerVersion("1.6.0-beta.2", "1.6.0"));
        assertFalse(UpdateService.isNewerVersion("1.6.0", "1.6.0-beta1"));

        // 測試版序列比較
        assertTrue(UpdateService.isNewerVersion("1.6.0-beta.1", "1.6.0-beta.2"));
        assertTrue(UpdateService.isNewerVersion("1.6.0-beta.2", "1.6.0-beta.10"));
        assertFalse(UpdateService.isNewerVersion("1.6.0-beta.10", "1.6.0-beta.2"));
    }

    @Test
    @DisplayName("測試 GitHub Markdown 轉 Minecraft 聊天排版")
    void testFormatMarkdown() {
        String md = """
                # AFly v1.6.0
                ## 新增功能
                - **自動更新機制**：支援雙軌檢查
                - 新增 `/afly update` 指令
                ### 修復問題
                - 修復邊界掉落傷害判定
                """;

        List<String> formatted = UpdateService.formatMarkdown(md, 10);
        assertNotNull(formatted);
        assertFalse(formatted.isEmpty());

        // 驗證標題轉換包含 §6§l===
        assertTrue(formatted.stream().anyMatch(l -> l.contains("§6§l===")));
        // 驗證次標題轉換包含 §e§l▸
        assertTrue(formatted.stream().anyMatch(l -> l.contains("§e§l▸")));
        // 驗證清單項轉換包含 •
        assertTrue(formatted.stream().anyMatch(l -> l.contains("•")));
        // 驗證粗體轉換
        assertTrue(formatted.stream().anyMatch(l -> l.contains("§e§l自動更新機制§r§7")));
    }
}
