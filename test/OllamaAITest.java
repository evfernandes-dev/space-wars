import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class OllamaAITest {
    private static final String LENTA = "{\"response\":\"atrasada\"}";
    private static volatile String corpo;

    public static void main(String[] args) throws Exception {
        var servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var liberar = new CountDownLatch(1);
        servidor.createContext("/", troca -> {
            try (troca) {
                troca.getRequestBody().readAllBytes();
                byte[] dados = corpo.getBytes(StandardCharsets.UTF_8);
                troca.sendResponseHeaders(200, dados.length);
                if (corpo.equals(LENTA)) {
                    liberar.await(5, TimeUnit.SECONDS);
                }
                troca.getResponseBody().write(dados);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        servidor.start();
        try {
            URI url = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort());
            var ia = new OllamaAI(url, Duration.ofSeconds(1));
            verificar(ia, "{\"response\":\" ok \"}", "ok");
            verificar(ia, "", null);
            verificar(ia, "{\"response\":\" \\n \"}", null);
            verificar(ia, "{\"response\":42}", null);
            verificar(ia, "{\"response\":\"incompleta}", null);
            verificar(ia, "{\"response\":\"erro\\q\"}", null);
            verificar(ia, "{\"response\":\"olá\"}", "olá");
            verificar(ia, "{\"response\":\"olá\\u001b\\tviajante\"}", "olá viajante");
            verificar(ia, LENTA, null);
            liberar.countDown();
            verificar(ia, "{\"response\":\"\\\"voltei\\\"\",\"done\":true}", "\"voltei\"");
        } finally {
            liberar.countDown();
            servidor.stop(0);
        }
    }

    private static void verificar(OllamaAI ia, String json, String esperado) throws Exception {
        corpo = json;
        String texto = ia.gerarAsync("teste", 1, 10).get(3, TimeUnit.SECONDS);
        if (!java.util.Objects.equals(esperado, texto) || ia.estaOcupado()
                || !Boolean.valueOf(esperado != null).equals(ia.estaOnline())) {
            throw new AssertionError("Resposta ou estado incorreto para: " + json);
        }
    }
}
