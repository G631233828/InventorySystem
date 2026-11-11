package zhongchiedu.compent;

import java.util.HashMap;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.baidu.aip.speech.AipSpeech;
import com.baidu.aip.speech.TtsResponse;

/**
 * 百度语音识别工具（短语音识别，<=60s）。
 * 密钥通过配置注入，默认值为用户提供的值，亦可用环境变量 BAIDU_ASR_* 覆盖。
 */
@Component
public class BaiduSpeechUtil {

	private static final Logger log = LoggerFactory.getLogger(BaiduSpeechUtil.class);

	@Value("${baidu.asr.app-id:124658205}")
	private String appId;

	@Value("${baidu.asr.api-key:6ogjcsf9jWdFdsYWhMDkqDSW}")
	private String apiKey;

	@Value("${baidu.asr.secret-key:UiUosli7rgJEGux2kHHAmsRMELga20it}")
	private String secretKey;

	private volatile AipSpeech client;

	private AipSpeech getClient() {
		if (client == null) {
			synchronized (this) {
				if (client == null) {
					client = new AipSpeech(appId, apiKey, secretKey);
					// 建立连接超时与网络超时
					client.setConnectionTimeoutInMillis(5000);
					client.setSocketTimeoutInMillis(60000);
				}
			}
		}
		return client;
	}

	/**
	 * 识别音频为文本。
	 * 
	 * @param audio       音频字节（建议 16k/16bit/单声道 pcm 或 wav）
	 * @param format      "pcm" 或 "wav"
	 * @param rate        采样率，默认 16000
	 * @return 识别出的文本；失败返回 null
	 */
	public String recognize(byte[] audio, String format, int rate) {
		try {
			JSONObject res = getClient().asr(audio, format, rate, null);
			log.info("百度ASR返回: {}", res);
			if (res == null) {
				return null;
			}
			int errNo = res.optInt("err_no", -1);
			if (errNo == 0) {
				StringBuilder sb = new StringBuilder();
				Object result = res.opt("result");
				if (result instanceof org.json.JSONArray) {
					org.json.JSONArray arr = (org.json.JSONArray) result;
					for (int i = 0; i < arr.length(); i++) {
						sb.append(arr.getString(i));
					}
				}
				// 去掉百度识别结果末尾常见的句号/逗号，便于后续解析
				return sb.toString().replaceAll("[，。,.\\s]+$", "");
			}
			log.warn("百度ASR识别失败: err_no={}, err_msg={}", errNo, res.optString("err_msg"));
			return null;
		} catch (Exception e) {
			log.error("百度ASR调用异常", e);
			return null;
		}
	}

	/**
	 * 文本转语音（百度TTS）。需要公网可达百度服务；失败时返回 null。
	 * 
	 * @param text 要朗读的文本（建议不超过 1024 字节/约 512 汉字）
	 * @return MP3 音频字节；失败返回 null
	 */
	public byte[] synthesize(String text) {
		if (text == null || text.trim().isEmpty()) {
			return null;
		}
		try {
			HashMap<String, Object> options = new HashMap<>();
			options.put("spd", "5"); // 语速 0-9
			options.put("pit", "5"); // 音调 0-9
			options.put("vol", "5"); // 音量 0-15
			options.put("per", "0"); // 发音人 0=女声
			options.put("aue", "3"); // 3=mp3
			TtsResponse res = getClient().synthesis(text, "zh", 1, options);
			if (res == null) {
				return null;
			}
			byte[] data = res.getData();
			if (data != null && data.length > 0) {
				return data;
			}
			log.warn("百度TTS合成失败: result={}", res.getResult());
			return null;
		} catch (Exception e) {
			log.error("百度TTS调用异常", e);
			return null;
		}
	}
}
