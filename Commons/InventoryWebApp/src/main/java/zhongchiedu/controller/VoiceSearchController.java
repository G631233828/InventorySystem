package zhongchiedu.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.servlet.http.HttpServletRequest;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import net.sourceforge.pinyin4j.PinyinHelper;
import net.sourceforge.pinyin4j.format.HanyuPinyinCaseType;
import net.sourceforge.pinyin4j.format.HanyuPinyinOutputFormat;
import net.sourceforge.pinyin4j.format.HanyuPinyinToneType;

import zhongchiedu.common.utils.BasicDataResult;
import zhongchiedu.common.utils.Common;
import zhongchiedu.compent.BaiduSpeechUtil;
import zhongchiedu.inventory.pojo.Stock;

/**
 * 手机端语音查库存（演示/测试入口，映射在 /wechat/voiceSearch 下，Shiro 中 /wechat/** 已匿名）。
 * 流程：手机录音 -> 浏览器转16k单声道WAV -> 上传/recognize 调百度ASR -> 文本 -> /search 查库存。
 *
 * 匹配机制（多策略融合）：
 *   1) 分词精准(AND)：所有词在 名称/型号 上都命中，如 "一体机 A850"
 *   2) 分词宽松(OR) ：任一词命中，自动补充召回
 *   3) 拼音/首字母  ：基于 pinyin4j，"罗技" 可用 luoji / lj 查询
 *   4) 数字容错     ：语音把型号读成中文数字时（八五零->850）自动纠正
 * 默认 auto：先精准，查不到再自动补充宽松+拼音；也可通过 mode 参数手动指定。
 */
@Controller
@RequestMapping("/wechat/voiceSearch")
public class VoiceSearchController {

	@Autowired
	private BaiduSpeechUtil baiduSpeechUtil;

	@Autowired
	private MongoTemplate mongoTemplate;

	private static final Logger log = LoggerFactory.getLogger(VoiceSearchController.class);

	private static final Pattern PREFIX = Pattern.compile(
			"^(我想|我要|帮我|请|麻烦|能不能|可否)?(查(一)?(下|询|找|看)?|搜索|找(一)?(下)?|看看|查询|搜一下|搜)\\s*");

	// 中文数字 -> 阿拉伯（仅用于型号位，避免误伤中文词）
	private static final Map<Character, Integer> CN_DIGIT = new HashMap<>();
	static {
		CN_DIGIT.put('零', 0); CN_DIGIT.put('〇', 0); CN_DIGIT.put('一', 1);
		CN_DIGIT.put('两', 2); CN_DIGIT.put('二', 2); CN_DIGIT.put('三', 3);
		CN_DIGIT.put('四', 4); CN_DIGIT.put('五', 5); CN_DIGIT.put('六', 6);
		CN_DIGIT.put('七', 7); CN_DIGIT.put('八', 8); CN_DIGIT.put('九', 9);
	}

	// 拼音索引（懒加载，带上限防止大表 OOM）
	private volatile Map<String, String> pyFull = null;
	private volatile Map<String, String> pyInit = null;
	private volatile boolean pyBuilt = false;
	private static final int PY_MAX = 5000;

	@GetMapping
	public String index(HttpServletRequest request) {
		return "voiceSearch";
	}

	/**
	 * 接收前端上传的 WAV 音频（16k/16bit/单声道），调用百度识别为文本。
	 */
	@PostMapping("/recognize")
	@ResponseBody
	public BasicDataResult recognize(@RequestParam("file") MultipartFile file) {
		if (file == null || file.isEmpty()) {
			return new BasicDataResult(400, "未收到音频", null);
		}
		try {
			String text = baiduSpeechUtil.recognize(file.getBytes(), "wav", 16000);
			if (text == null || text.trim().isEmpty()) {
				return new BasicDataResult(500, "识别失败，请重试或直接输入文字", null);
			}
			return new BasicDataResult(200, "识别成功", text.trim());
		} catch (Exception e) {
			return new BasicDataResult(500, "识别异常：" + e.getMessage(), null);
		}
	}

	/**
	 * 根据识别文本查询库存。支持 mode=auto(默认)/exact/fuzzy/pinyin。
	 * 自动融合多种匹配机制，并返回实际采用的机制列表 matchModes。
	 */
	@PostMapping("/search")
	@ResponseBody
	public BasicDataResult search(@RequestParam("text") String text,
			@RequestParam(value = "mode", defaultValue = "auto") String mode) {
		String raw = clean(text);
		// 全角转半角（避免语音把 A 读成全角Ａ、8 读成８导致型号 token 丢失）
		String half = toHalfWidth(raw);
		String kwDisplay = half.trim();
		// 数字中文 -> 阿拉伯（型号容错），再去除所有空白，使"一体机 A850"与"一体机A850"等价
		String kw = cnNumToArabic(half).replaceAll("\\s+", "");
		if (kw == null || kw.trim().isEmpty()) {
			return new BasicDataResult(400, "请输入设备名称或型号再查询", null);
		}
		kw = kw.trim();
		List<String> tokens = splitQueryTokens(kw);
		if (tokens.isEmpty()) {
			return new BasicDataResult(400, "请输入设备名称或型号再查询", null);
		}

		List<String> modes = new ArrayList<>();
		List<Stock> merged = new ArrayList<>();

		String m = ("auto".equalsIgnoreCase(mode)) ? "auto" : mode.toLowerCase();
		if ("exact".equals(m)) {
			merged = queryByTokens(tokens, true);
			if (!merged.isEmpty()) {
				modes.add("分词精准匹配");
			}
		} else if ("fuzzy".equals(m)) {
			merged = queryByTokens(tokens, false);
			if (!merged.isEmpty()) {
				modes.add("分词宽松匹配");
			}
		} else if ("pinyin".equals(m)) {
			merged = queryByPinyin(kw.toLowerCase());
			if (!merged.isEmpty()) {
				modes.add("拼音/首字母匹配");
			}
		} else { // auto：精准优先，查不到再自动补充
			List<Stock> and = queryByTokens(tokens, true);
			if (!and.isEmpty()) {
				merged = and;
				modes.add("分词精准匹配(全部词命中)");
			} else {
				List<Stock> orList = queryByTokens(tokens, false);
				List<Stock> pyList = queryByPinyin(kw.toLowerCase());
				Map<String, Stock> dedup = new LinkedHashMap<>();
				for (Stock s : orList) {
					if (s.getId() != null) {
						dedup.put(s.getId(), s);
					}
				}
				for (Stock s : pyList) {
					if (s.getId() != null) {
						dedup.put(s.getId(), s);
					}
				}
				merged = new ArrayList<>(dedup.values());
				if (!orList.isEmpty()) {
					modes.add("分词宽松匹配");
				}
				if (!pyList.isEmpty()) {
					modes.add("拼音/首字母匹配");
				}
			}
		}

		// 库存总量（对全部命中内存求和）
		double inventorySum = 0;
		for (Stock s : merged) {
			if (s.getInventory() instanceof Number) {
				inventorySum += ((Number) s.getInventory()).doubleValue();
			}
		}

		long total = merged.size();
		int show = Math.min(20, merged.size());
		List<Stock> showList = merged.subList(0, show);

		// 口语化摘要：用于语音朗读"有多少数据"
		String summary;
		if (total == 0) {
			summary = "没有找到" + kw + "相关的库存记录，换个名称或型号再试试。";
		} else {
			summary = "为您查到" + kw + "相关库存共" + total + "条，库存总量"
					+ formatNum(inventorySum) + "件"
					+ (total > show ? ("，下面只显示前" + show + "条。") : "。");
		}

		Map<String, Object> data = new HashMap<>();
		data.put("keyword", kwDisplay);
		data.put("count", show);
		data.put("total", total);
		data.put("inventorySum", inventorySum);
		data.put("summary", summary);
		data.put("matchModes", modes);
		// 轻量投影：避免 @DBRef 区域等大对象序列化问题，只取必要字段
		List<Map<String, Object>> rows = new ArrayList<>();
		for (Stock s : showList) {
			Map<String, Object> mm = new LinkedHashMap<>();
			mm.put("id", s.getId());
			mm.put("name", s.getName());
			mm.put("model", s.getModel());
			mm.put("inventory", s.getInventory());
			mm.put("unit", s.getUnit());
			if (s.getArea() != null && s.getArea().getName() != null) {
				mm.put("area", s.getArea().getName());
			} else {
				mm.put("area", "");
			}
			rows.add(mm);
		}
		data.put("list", rows);
		return new BasicDataResult(200, "查询成功", data);
	}

	/**
	 * 语音合成端点：把文本交给百度 TTS 合成 MP3 返回（需公网可达百度）。
	 * 前端优先使用浏览器自带 speechSynthesis；当浏览器不支持时降级调用本端点。
	 */
	@PostMapping("/speak")
	@ResponseBody
	public ResponseEntity<byte[]> speak(@RequestParam("text") String text) {
		byte[] mp3 = baiduSpeechUtil.synthesize(text);
		if (mp3 == null) {
			return ResponseEntity.status(500).body(null);
		}
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_TYPE, "audio/mpeg")
				.body(mp3);
	}

	private static String formatNum(double n) {
		if (n == (long) n) {
			return String.valueOf((long) n);
		}
		return String.format("%.1f", n);
	}

	/**
	 * 按 token 在 name/model 上做正则匹配；andMode=true 要求全部 token 命中，否则任一命中。
	 */
	private List<Stock> queryByTokens(List<String> tokens, boolean andMode) {
		Criteria crit;
		if (tokens.size() == 1) {
			String t = Common.escapeExprSpecialWord(tokens.get(0));
			crit = new Criteria().orOperator(
					Criteria.where("name").regex(t, "i"),
					Criteria.where("model").regex(t, "i"));
		} else {
			Criteria[] arr = new Criteria[tokens.size()];
			for (int i = 0; i < tokens.size(); i++) {
				String t = Common.escapeExprSpecialWord(tokens.get(i));
				arr[i] = new Criteria().orOperator(
						Criteria.where("name").regex(t, "i"),
						Criteria.where("model").regex(t, "i"));
			}
			crit = andMode ? new Criteria().andOperator(arr)
						  : new Criteria().orOperator(arr);
		}
		crit.and("isDelete").is(false);
		return mongoTemplate.find(new Query(crit).limit(200), Stock.class);
	}

	/**
	 * 拼音/首字母匹配：基于懒加载的内存拼音索引（全拼 + 首字母），命中后回查库存。
	 * 仅当查询词包含英文字母时才参与，避免中文误入。
	 */
	private List<Stock> queryByPinyin(String q) {
		if (q == null || q.trim().isEmpty() || !q.matches(".*[a-zA-Z].*")) {
			return new ArrayList<>();
		}
		ensurePyIndex();
		if (pyFull == null) {
			return new ArrayList<>();
		}
		List<String> ids = new ArrayList<>();
		for (Entry<String, String> e : pyFull.entrySet()) {
			String v = e.getValue();
			if (v != null && v.contains(q)) {
				ids.add(e.getKey());
				continue;
			}
			String iv = pyInit.get(e.getKey());
			if (iv != null && iv.contains(q)) {
				ids.add(e.getKey());
			}
		}
		if (ids.isEmpty()) {
			return new ArrayList<>();
		}
		Criteria c = new Criteria().andOperator(
				Criteria.where("id").in(ids),
				Criteria.where("isDelete").is(false));
		return mongoTemplate.find(new Query(c).limit(200), Stock.class);
	}

	private synchronized void ensurePyIndex() {
		if (pyBuilt) {
			return;
		}
		try {
			Map<String, String> full = new HashMap<>();
			Map<String, String> init = new HashMap<>();
			Query q = new Query(Criteria.where("isDelete").is(false));
			q.fields().include("name").include("model").include("id");
			q.limit(PY_MAX);
			List<Stock> all = mongoTemplate.find(q, Stock.class);
			for (Stock s : all) {
				if (s.getId() == null) {
					continue;
				}
				String n = (s.getName() == null ? "" : s.getName())
						+ (s.getModel() == null ? "" : s.getModel());
				full.put(s.getId(), toPinyin(n, false));
				init.put(s.getId(), toPinyin(n, true));
			}
			pyFull = full;
			pyInit = init;
			pyBuilt = true;
			log.info("拼音索引构建完成，共 {} 条（上限 {}）", full.size(), PY_MAX);
		} catch (Exception e) {
			log.warn("拼音索引构建失败，禁用拼音匹配: {}", e.getMessage());
			pyBuilt = true; // 防止反复重试
			pyFull = new HashMap<>();
			pyInit = new HashMap<>();
		}
	}

	/** 汉字转拼音；initialOnly=true 时只取首字母。非汉字原样小写保留。 */
	private String toPinyin(String s, boolean initialOnly) {
		if (s == null) {
			return "";
		}
		HanyuPinyinOutputFormat fmt = new HanyuPinyinOutputFormat();
		fmt.setCaseType(HanyuPinyinCaseType.LOWERCASE);
		fmt.setToneType(HanyuPinyinToneType.WITHOUT_TONE);
		StringBuilder sb = new StringBuilder();
		for (char c : s.toCharArray()) {
			if (isHan(c)) {
				try {
					String[] p = PinyinHelper.toHanyuPinyinStringArray(c, fmt);
					if (p != null && p.length > 0) {
						sb.append(initialOnly ? p[0].charAt(0) : p[0]);
					} else {
						sb.append(Character.toLowerCase(c));
					}
				} catch (Exception ex) {
					sb.append(Character.toLowerCase(c));
				}
			} else {
				sb.append(Character.toLowerCase(c));
			}
		}
		return sb.toString();
	}

	/**
	 * 中文数字 -> 阿拉伯（型号位容错）。仅当连续中文数字的上下文不是汉字时才转换，
	 * 避免把"一体机"里的"一"误转成"1体机"。例："A八五零"->"A850"，"三二"->"32"。
	 */
	private String cnNumToArabic(String text) {
		if (text == null) {
			return text;
		}
		char[] cs = text.toCharArray();
		StringBuilder out = new StringBuilder();
		StringBuilder buf = new StringBuilder();
		for (int i = 0; i < cs.length; i++) {
			char c = cs[i];
		if (CN_DIGIT.containsKey(c)) {
			char prev = i > 0 ? cs[i - 1] : ' ';
			char next = i < cs.length - 1 ? cs[i + 1] : ' ';
			// 仅当该中文数字被“非数字的中文汉字”包围时，才视为中文词的一部分而保留
			// （如“一体机”的“一”被“体”“机”包围）；连续的中文数字（型号逐位读法“八五零”）
			// 整体转为阿拉伯数字。
			boolean prevWordHan = isHan(prev) && !CN_DIGIT.containsKey(prev);
			boolean nextWordHan = isHan(next) && !CN_DIGIT.containsKey(next);
			if (prevWordHan || nextWordHan) {
				if (buf.length() > 0) {
					out.append(buf);
					buf.setLength(0);
				}
				out.append(c);
			} else {
				buf.append(CN_DIGIT.get(c));
			}
		} else {
				if (buf.length() > 0) {
					out.append(buf);
					buf.setLength(0);
				}
				out.append(c);
			}
		}
		if (buf.length() > 0) {
			out.append(buf);
		}
		return out.toString();
	}

	private static boolean isHan(char c) {
		return c >= 0x4E00 && c <= 0x9FA5;
	}

	/** 全角字符转半角（Ａ８５０ -> A850），空格类全角转普通空格并压缩。 */
	private static String toHalfWidth(String s) {
		if (s == null) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (char c : s.toCharArray()) {
			if (c == 0x3000) {
				sb.append(' ');
			} else if (c >= 0xFF01 && c <= 0xFF5E) {
				sb.append((char) (c - 0xFEE0));
			} else {
				sb.append(c);
			}
		}
		return sb.toString();
	}

	/**
	 * 把查询词拆成多个 token：连续字母/数字串视为型号，其余（中文/符号）视为名称。
	 * 例如"一体机A850" -> ["一体机","A850"]；这样无论库里是连写、带空格还是名称/型号分存都能命中。
	 */
	private List<String> splitQueryTokens(String kw) {
		List<String> tokens = new ArrayList<>();
		Matcher m = Pattern.compile("[A-Za-z0-9][A-Za-z0-9\\-/:.]*").matcher(kw);
		while (m.find()) {
			String t = m.group().trim();
			if (!t.isEmpty()) {
				tokens.add(t);
			}
		}
		String namePart = kw.replaceAll("[A-Za-z0-9\\-/:.]", "").replaceAll("\\s+", "").trim();
		if (!namePart.isEmpty()) {
			tokens.add(namePart);
		}
		return tokens;
	}

	/**
	 * 去掉口语化前缀（"查一下""我要查"等），其余作为查询关键词。
	 */
	private String clean(String text) {
		if (text == null) {
			return "";
		}
		String t = text.trim();
		// 去掉常见前缀
		t = PREFIX.matcher(t).replaceFirst("");
		// 去掉结尾的"的库存""还有多少"等冗余
		t = t.replaceAll("(的)?(库存|数量|还有多少|有多少|在哪|在哪里)$", "").trim();
		return t;
	}
}
