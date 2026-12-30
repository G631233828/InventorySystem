package zhongchiedu.controller.inventory;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.servlet.http.HttpServletResponse;

import org.apache.shiro.authz.annotation.RequiresPermissions;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 数据备份模块：展示宿主机定时备份列表、手动触发备份、鉴权下载备份包。
 * 备份目录通过宿主机 bind mount 映射到容器 /zc/inventory-backup，实际 dump 由宿主机脚本执行。
 */
@Controller
@RequestMapping("/backup")
public class BackupController {

	private static final Pattern BACKUP_NAME = Pattern.compile("^inventory_\\d{8}_\\d{6}\\.tar\\.gz$");
	private static final String DEFAULT_DIR = "/zc/inventory-backup";
	private final ObjectMapper mapper = new ObjectMapper();

	private File backupDir() {
		File dir = new File(DEFAULT_DIR);
		if (!dir.isDirectory()) {
			dir = new File(System.getProperty("java.io.tmpdir"), "inventory-backup");
		}
		return dir;
	}

	@SuppressWarnings("unchecked")
	private List<Map<String, Object>> readIndex(File dir) {
		File idx = new File(dir, "index.json");
		if (!idx.isFile()) {
			return new ArrayList<>();
		}
		try {
			Map<String, Object> root = this.mapper.readValue(idx, Map.class);
			Object items = root == null ? null : root.get("items");
			if (!(items instanceof List)) {
				return new ArrayList<>();
			}
			List<Map<String, Object>> result = new ArrayList<>();
			for (Object o : (List<Object>) items) {
				if (!(o instanceof Map)) {
					continue;
				}
				Map<String, Object> row = (Map<String, Object>) o;
				String name = String.valueOf(row.get("name") == null ? "" : row.get("name"));
				if (!BACKUP_NAME.matcher(name).matches() || !new File(dir, name).isFile()) {
					continue;
				}
				Map<String, Object> item = new HashMap<>();
				item.put("name", name);
				item.put("time", String.valueOf(row.get("time") == null ? "" : row.get("time")));
				long size = 0;
				try {
					size = ((Number) row.get("size")).longValue();
				} catch (Exception ignored) {
					size = new File(dir, name).length();
				}
				item.put("size", size);
				item.put("sizeText", formatSize(size));
				String mode = String.valueOf(row.get("mode") == null ? "auto" : row.get("mode"));
				item.put("modeText", "manual".equals(mode) ? "手动" : "自动");
				result.add(item);
			}
			return result;
		} catch (Exception e) {
			return new ArrayList<>();
		}
	}

	private static String formatSize(long bytes) {
		if (bytes < 1024) {
			return bytes + " B";
		}
		if (bytes < 1024 * 1024) {
			return String.format("%.1f KB", bytes / 1024.0);
		}
		return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
	}

	@GetMapping
	@RequiresPermissions("backup:list")
	public String list(Model model, @RequestParam(value = "queued", defaultValue = "") String queued) {
		File dir = this.backupDir();
		List<Map<String, Object>> items = this.readIndex(dir);
		long totalBytes = 0;
		for (Map<String, Object> item : items) {
			totalBytes += ((Number) item.get("size")).longValue();
		}
		model.addAttribute("backups", items);
		model.addAttribute("totalCount", items.size());
		model.addAttribute("totalSizeText", formatSize(totalBytes));
		model.addAttribute("queued", "1".equals(queued));
		model.addAttribute("dirExists", "/zc/inventory-backup".equals(dir.getPath()) && dir.isDirectory());
		return "admin/backup/list";
	}

	@PostMapping("/trigger")
	@RequiresPermissions("backup:list")
	public String trigger() {
		File dir = this.backupDir();
		File flag = new File(dir, "trigger.flag");
		if (!flag.exists()) {
			try {
				Files.write(flag.toPath(), new byte[0], StandardOpenOption.CREATE_NEW);
			} catch (IOException ignored) {
			}
		}
		return "redirect:/backup?queued=1";
	}

	@GetMapping("/download")
	@RequiresPermissions("backup:list")
	public void download(@RequestParam("name") String name, HttpServletResponse response) throws IOException {
		if (name == null || !BACKUP_NAME.matcher(name).matches()) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST, "非法的备份文件名");
			return;
		}
		File file = new File(this.backupDir(), name);
		if (!file.isFile()) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND, "备份文件不存在");
			return;
		}
		response.setContentType("application/gzip");
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setHeader("Content-Disposition", "attachment; filename=\"" + name + "\"");
		response.setContentLengthLong(file.length());
		try (OutputStream out = response.getOutputStream()) {
			Files.copy(file.toPath(), out);
		}
	}
}
