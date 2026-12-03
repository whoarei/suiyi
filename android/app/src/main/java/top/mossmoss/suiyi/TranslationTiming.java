package top.mossmoss.suiyi;

record TranslationTiming(int characters, int lines) {
    static final int WAIT_HINT_MS = 15_000;

    static TranslationTiming of(String source) {
        String normalized = source.replace("\r\n", "\n").replace('\r', '\n');
        int lines = 1;
        for (int i = 0; i < normalized.length(); i++) {
            if (normalized.charAt(i) == '\n') lines++;
        }
        return new TranslationTiming(normalized.codePointCount(0, normalized.length()), lines);
    }

    int timeoutMillis() {
        if (characters > 600) return 90_000;
        if (characters > 120 || lines >= 6) return 60_000;
        return 30_000;
    }
}
