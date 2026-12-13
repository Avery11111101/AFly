package io.github.avery11111102.afly.update;

import io.github.avery11111102.afly.Lang;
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

    @Test
    @DisplayName("測試 GitHub URL 與 JAR 檔名路徑遍歷防護")
    void testUrlAndPathValidation() {
        assertTrue(UpdateService.isAllowedGitHubUrl("https://api.github.com/repos/Avery11111101/AFly/releases"));
        assertTrue(UpdateService.isAllowedGitHubUrl("https://objects.githubusercontent.com/github-production-release-asset/AFly.jar"));
        assertFalse(UpdateService.isAllowedGitHubUrl("http://github.com/Avery11111101/AFly/releases/download/v1.0/AFly.jar"));
        assertFalse(UpdateService.isAllowedGitHubUrl("https://127.0.0.1/AFly.jar"));
        assertFalse(UpdateService.isAllowedGitHubUrl("https://github.com.evil.com/AFly.jar"));

        assertEquals("AFly-1.7.1.jar", UpdateService.sanitizeJarFileName("AFly-1.7.1.jar"));
        assertNull(UpdateService.sanitizeJarFileName("../../server.jar"));
        assertNull(UpdateService.sanitizeJarFileName("..\\server.jar"));
        assertNull(UpdateService.sanitizeJarFileName("sub/AFly.jar"));
        assertNull(UpdateService.sanitizeJarFileName("AFly.txt"));
        assertNull(UpdateService.sanitizeJarFileName(""));
    }

    @Test
    @DisplayName("測試遠端文字淨化、超大預發布版號與語言代碼白名單")
    void testSanitizationAndPreReleaseOverflow() {
        assertEquals("v1.8.0klalert", UpdateService.sanitizeText("v1.8.0§k§l\r\nalert\u001b"));
        List<String> md = UpdateService.formatMarkdown("- §c§k惡意樣式\u001b測試", 5);
        assertFalse(md.get(0).contains("§k"));
        assertFalse(md.get(0).contains("\u001b"));

        assertTrue(UpdateService.isNewerVersion("1.8.0-20261213001000", "1.8.0-20261213001001"));
        assertFalse(UpdateService.isNewerVersion("1.8.0-20261213001001", "1.8.0-20261213001000"));

        assertTrue(Lang.isValidLanguageCode("en"));
        assertTrue(Lang.isValidLanguageCode("zh_TW"));
        assertTrue(Lang.isValidLanguageCode("zh-CN"));
        assertFalse(Lang.isValidLanguageCode("../config"));
        assertFalse(Lang.isValidLanguageCode("en/zh"));
        assertFalse(Lang.isValidLanguageCode(""));
        assertFalse(Lang.isValidLanguageCode(null));
    }
}
