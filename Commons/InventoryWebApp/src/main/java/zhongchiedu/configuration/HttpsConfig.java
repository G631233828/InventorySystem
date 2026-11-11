package zhongchiedu.configuration;

import org.apache.catalina.connector.Connector;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 双端口配置：当 server.ssl.enabled=true 时，主端口走 HTTPS（server.port），
 * 同时额外暴露一个 HTTP 端口（http.port）供原有功能/文字查询使用。
 * 手机录音必须在 HTTPS 下进行，因此语音页走 HTTPS 端口。
 * 未启用 SSL 时不附加额外连接器，生产环境（仅 HTTP）不受影响。
 */
@Configuration
public class HttpsConfig {

    @Value("${server.ssl.enabled:false}")
    private boolean sslEnabled;

    @Value("${http.port:8080}")
    private int httpPort;

    @Bean
    public TomcatServletWebServerFactory servletContainer() {
        TomcatServletWebServerFactory tomcat = new TomcatServletWebServerFactory();
        if (sslEnabled) {
            tomcat.addAdditionalTomcatConnectors(createHttpConnector());
        }
        return tomcat;
    }

    private Connector createHttpConnector() {
        Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
        connector.setScheme("http");
        connector.setPort(httpPort);
        connector.setSecure(false);
        return connector;
    }
}
