package zhongchiedu.wechat.compent;

import java.util.HashMap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.baidu.aip.speech.AipSpeech;

/**
 * 百度短语音识别封装（依赖仓库 Common-Utils 已引入的 com.baidu.aip:java-sdk）。
 * 密钥通过 application.yml 的 baidu.asr.* 注入，支持环境变量 BAIDU_ASR_* 覆盖。
 */
@Component
public class BaiduSpeechUtil {

	private static final Logger log = LoggerFactory.getLogger(BaiduSpeechUtil.class);

	private final AipSpeech client;

	public BaiduSpeechUtil(@Value("${baidu.asr.app-id}") String appId,
			@Value("${baidu.asr.api-key}") String apiKey,
			@Value("${baidu.asr.secret-key}") String secretKey) {
		if (appId != null && !appId.isEmpty() && apiKey != null && secretKey != null) {
			this.client = new AipSpeech(appId, apiKey, secretKey);
			this.client.setConnectionTimeoutInMillis(5000);
			this.client.setSocketTimeoutInMillis(10000);
		} else {
			this.client = null;
			log.warn("百度语音识别客户端未初始化：baidu.asr 配置不完整");
		}
	}

	/**
	 * 识别音频为文本。
	 * 
	 * @param audio  音频字节（建议 16k/16bit/单声道 pcm 或 wav）
	 * @param format "pcm" 或 "wav"
	 * @return 识别出的文本
	 */
	public String recognize(byte[] audio, String format) {
		if (client == null) {
			throw new IllegalStateException("百度语音识别客户端未初始化，请检查 baidu.asr 配置");
		}
		if (audio == null || audio.length == 0) {
			throw new IllegalArgumentException("音频数据为空");
		}
		HashMap<String, Object> options = new HashMap<>();
		JSONObject res = client.asr(audio, format, 16000, options);
		if (res == null) {
			throw new RuntimeException("百度语音识别返回为空");
		}
		int errNo = res.optInt("err_no", -1);
		if (errNo != 0) {
			String errMsg = res.optString("err_msg", "未知错误");
			log.error("百度语音识别失败 err_no={} err_msg={}", errNo, errMsg);
			throw new RuntimeException("识别失败：" + errMsg);
		}
		JSONArray result = res.optJSONArray("result");
		if (result == null || result.length() == 0) {
			throw new RuntimeException("识别结果为空");
		}
		return result.getString(0).trim();
	}
}
