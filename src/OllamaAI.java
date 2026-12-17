import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Conversa com o Ollama de um jeito bem simples.
 *
 * Regras que o jogo precisa:
 * - só uma chamada por vez, porque o modelo é pequeno;
 * - tudo em segundo plano, para a tela não travar;
 * - se demorar ou der erro, devolve null e o jogo decide o que fazer;
 * - temperatura e seed mudam a cada chamada para o inimigo não repetir sempre a mesma ideia.
 */
public class OllamaAI {

    // Troque o modelo aqui se quiser outro (ex.: "qwen2.5:3b")
    public static final String MODELO = "llama3.2:1b";
    private static final Pattern CAMPO = Pattern.compile("[{,]\\s*\"response\"\\s*:\\s*\"");

    private final URI url;
    private final Duration timeout;
    private final HttpClient cliente;
    private final Random sorteio;

    private volatile boolean ocupado;
    private volatile Boolean online;

    public OllamaAI() {
        this(URI.create("http://localhost:11434/api/generate"), Duration.ofSeconds(12));
    }

    OllamaAI(URI url, Duration timeout) {
        this.url = url;
        this.timeout = timeout;
        this.cliente = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();

        this.sorteio = new Random();
    }

    public boolean estaOcupado() {
        return ocupado;
    }

    // null = ainda não sabemos, true = respondeu, false = falhou
    public Boolean estaOnline() {
        return online;
    }

    /**
     * Pede uma resposta curta ao modelo.
     * Retorna null (dentro do future) se já tiver chamada em andamento,
     * se estourar o tempo ou se der erro.
     */
    public synchronized CompletableFuture<String> gerarAsync(
            String prompt, double temperatura, int maxTokens) {
        if (ocupado) {
            return CompletableFuture.completedFuture(null);
        }

        ocupado = true;
        try {
            String corpo = "{"
                    + "\"model\":\"" + escapar(MODELO) + "\","
                    + "\"prompt\":\"" + escapar(prompt) + "\","
                    + "\"stream\":false,"
                    + "\"keep_alive\":\"15m\","
                    + "\"options\":{"
                    + "\"temperature\":" + temperatura + ","
                    + "\"top_p\":0.95,"
                    + "\"num_predict\":" + maxTokens + ","
                    + "\"seed\":" + sorteio.nextInt(1000000)
                    + "}}";

            HttpRequest requisicao = HttpRequest.newBuilder()
                    .uri(url)
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(corpo))
                    .build();

            var envio = cliente.sendAsync(requisicao, HttpResponse.BodyHandlers.ofString());
            // O prazo também cobre um corpo que para de chegar após os cabeçalhos.
            return envio.thenApply(resposta -> resposta.statusCode() == 200
                            ? pegarResponse(resposta.body().strip()) : "")
                    .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                    .exceptionally(erro -> {
                        envio.cancel(true);
                        return "";
                    })
                    .thenApply(this::concluir)
                    .copy();
        } catch (RuntimeException erro) {
            return CompletableFuture.completedFuture(concluir(""));
        }
    }

    private String concluir(String texto) {
        String resposta = texto.replaceAll("\\p{Cc}+", " ").strip();
        online = !resposta.isEmpty();
        ocupado = false;
        return resposta.isEmpty() ? null : resposta;
    }

    // Escapa o texto para montar o JSON na mão
    private String escapar(String texto) {
        return texto
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    // Pega o campo "response" do JSON sem biblioteca externa
    private String pegarResponse(String json) {
        if (!json.startsWith("{") || !json.endsWith("}")) {
            return "";
        }
        var campo = CAMPO.matcher(json);
        if (!campo.find()) {
            return "";
        }

        StringBuilder resultado = new StringBuilder();
        for (int i = campo.end(); i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"') {
                String resto = json.substring(i + 1).stripLeading();
                if (resto.equals("}") || resto.startsWith(",")
                        && resto.substring(1).stripLeading().startsWith("\"")) {
                    return resultado.toString();
                }
                return "";
            }
            if (c < 32) {
                return "";
            }
            if (c != '\\') {
                resultado.append(c);
                continue;
            }

            char escape = json.charAt(++i);
            switch (escape) {
                case '"', '\\', '/' -> resultado.append(escape);
                case 'n' -> resultado.append('\n');
                case 't' -> resultado.append('\t');
                case 'r' -> resultado.append('\r');
                case 'b' -> resultado.append('\b');
                case 'f' -> resultado.append('\f');
                case 'u' -> {
                    if (i + 4 >= json.length()) {
                        return "";
                    }
                    resultado.append((char) Integer.parseInt(json, i + 1, i + 5, 16));
                    i += 4;
                }
                default -> {
                    return "";
                }
            }
        }

        return "";
    }
}
