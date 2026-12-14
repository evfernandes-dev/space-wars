# Space Wars

A Java terminal shooter. Enemies use local movement rules when Ollama is
unavailable or returns an empty response.

## Run

Use JDK 21 or later. The JLine libraries are included in `lib/`.

```sh
javac -encoding UTF-8 -cp "lib/*" -d out src/*.java
java -cp "out:lib/*" Main
```

On Windows, run `java -cp "out;lib/*" Main` after compiling.
For optional model-driven attacks, start `ollama serve` and run
`ollama pull llama3.2:1b` in another terminal before playing.

## Controls

Move with WASD or the arrow keys, shoot with Space or F, and quit with Q.
Press R after game over to restart. In line mode, use WASD, F, Q or R
and press Enter after each command.

## Offline tests

After compiling, run the client checks against a local test server.

```sh
javac -encoding UTF-8 -cp out -d out test/OllamaAITest.java
java -cp out OllamaAITest
```

## License

MIT. See [LICENSE](LICENSE).
