package app.nexiquar.launcher.core;

import java.util.Locale;

/**
 * Le due edizioni Android del gioco (stesso package app.bangboo.dennyhunt,
 * stessa versione, asset diversi nella stessa release GitHub):
 *
 * <ul>
 *   <li>{@link #TOPPISSIMO}: flagship (es. Samsung S25), grafica massima.
 *       Asset {@code Bangboo-Denny-Hunt.apk} (file unico preferito); solo
 *       come fallback le parti {@code Bangboo-Denny-Hunt.apk.partNN}.</li>
 *   <li>{@link #OTTIMIZZATA}: telefoni deboli/fascia media (es. Redmi Note
 *       10 Pro), fluida e leggera. Asset
 *       {@code Bangboo-Denny-Hunt-Ottimizzata.apk} (file unico preferito);
 *       solo come fallback le parti
 *       {@code Bangboo-Denny-Hunt-Ottimizzata.apk.partNN}.</li>
 * </ul>
 *
 * Il nome asset va confrontato in modo ESATTO (vedi {@link Release}):
 * "Bangboo-Denny-Hunt.apk" e "Bangboo-Denny-Hunt-Ottimizzata.apk" non devono
 * mai essere confusi tra loro.
 */
public enum Edition {
    TOPPISSIMO("toppissimo", "Bangboo-Denny-Hunt.apk", "TOPPISSIMO",
            "TOPPISSIMO — per flagship come Samsung S25: grafica massima"),
    OTTIMIZZATA("ottimizzata", "Bangboo-Denny-Hunt-Ottimizzata.apk", "Ottimizzata",
            "Ottimizzata — per telefoni come Redmi Note 10 Pro: fluida e leggera");

    /** Valore salvato in SharedPreferences. */
    public final String id;
    /** Nome esatto dell'APK singolo nella release (le parti aggiungono .partNN). */
    public final String apkName;
    /** Nome breve da mostrare in UI. */
    public final String displayName;
    /** Descrizione completa per la card di scelta. */
    public final String description;

    Edition(String id, String apkName, String displayName, String description) {
        this.id = id;
        this.apkName = apkName;
        this.displayName = displayName;
        this.description = description;
    }

    public Edition other() {
        return this == TOPPISSIMO ? OTTIMIZZATA : TOPPISSIMO;
    }

    /** Edizione da id salvato, o null se assente/sconosciuto. */
    public static Edition fromId(String id) {
        if (id == null) return null;
        for (Edition e : values()) if (e.id.equals(id)) return e;
        return null;
    }

    // ------------------------------------------------------- Raccomandazione
    /**
     * Soglia RAM tra fascia media e alta. ActivityManager.MemoryInfo.totalMem
     * riporta meno della RAM "commerciale" (un telefono venduto come 8 GB ne
     * dichiara ~7,3–7,7 GiB, uno da 6 GB ~5,5 GiB): 7 GiB separa quindi i
     * telefoni da 6 GB (Ottimizzata) da quelli da 8 GB in su (TOPPISSIMO).
     */
    static final long RAM_HIGH_THRESHOLD_BYTES = 7L * 1024 * 1024 * 1024;

    /**
     * Edizione consigliata per questo telefono. Funzione pura (testabile su
     * JVM): l'utente può sempre scegliere l'altra edizione.
     *
     * Regole, in ordine:
     * 1. modello noto di fascia media (Redmi Note, Galaxy A/M/F, Moto G/E,
     *    Poco M/X, Pixel "a", …) → Ottimizzata, anche con 8 GB di RAM
     *    (la GPU resta quella di fascia media);
     * 2. Android datato (SDK &lt; 29, cioè prima di Android 10) → Ottimizzata;
     * 3. RAM totale sotto la soglia (≈ telefoni da 6 GB o meno, o RAM
     *    sconosciuta senza modello noto) → Ottimizzata;
     * 4. modello noto flagship (Galaxy S/Z, Pixel non-"a", Poco F, …) con
     *    RAM adeguata o sconosciuta → TOPPISSIMO;
     * 5. in dubbio decide la RAM: ≥ soglia (≈ 8 GB commerciali) →
     *    TOPPISSIMO, sotto → Ottimizzata.
     *
     * @param totalRamBytes RAM totale da ActivityManager.MemoryInfo, 0/negativo se ignota
     * @param manufacturer  Build.MANUFACTURER (può essere null)
     * @param model         Build.MODEL (può essere null; spesso è un codice, es. "SM-S931B")
     * @param sdkInt        Build.VERSION.SDK_INT, 0 se ignoto
     */
    public static Edition recommend(long totalRamBytes, String manufacturer,
                                    String model, int sdkInt) {
        String device = ((manufacturer == null ? "" : manufacturer) + " "
                + (model == null ? "" : model)).toLowerCase(Locale.ROOT).trim();

        if (isKnownMidRange(device)) return OTTIMIZZATA;
        if (sdkInt > 0 && sdkInt < 29) return OTTIMIZZATA;
        boolean ramKnown = totalRamBytes > 0;
        boolean ramHigh = ramKnown && totalRamBytes >= RAM_HIGH_THRESHOLD_BYTES;
        if (ramKnown && !ramHigh) return OTTIMIZZATA;
        if (isKnownFlagship(device)) return TOPPISSIMO;
        return ramHigh ? TOPPISSIMO : OTTIMIZZATA;
    }

    /** Modelli/serie noti di fascia media o economica (match su "produttore modello" minuscolo). */
    private static boolean isKnownMidRange(String d) {
        if (d.isEmpty()) return false;
        // Samsung fascia media: Galaxy A/M/F e codici SM-A…, SM-M…, SM-F1/2/4… (SM-F9… è il Fold)
        if (containsAny(d, "galaxy a", "galaxy m", "galaxy f", "sm-a", "sm-m")) return true;
        if (d.contains("sm-f") && !d.contains("sm-f9")) return true;
        // Xiaomi/Redmi/Poco fascia media (Redmi Note 10 Pro = codici M2101K6…)
        if (containsAny(d, "redmi note", "redmi 1", "redmi 9", "redmi a", "redmi c",
                "m2101k6", "poco m", "poco x", "poco c")) return true;
        // Google Pixel serie "a" (6a, 7a, 8a, 9a…)
        if (d.matches(".*pixel \\d+a\\b.*")) return true;
        // Motorola, Realme, Oppo, Vivo, Honor, Nokia e marchi economici
        if (containsAny(d, "moto g", "moto e", "realme c", "realme narzo",
                "oppo a", "vivo y", "honor x", "nokia", "infinix", "tecno",
                "itel", "tcl", "oneplus nord", "nothing phone 2a")) return true;
        return false;
    }

    /** Modelli/serie noti flagship (match su "produttore modello" minuscolo). */
    private static boolean isKnownFlagship(String d) {
        if (d.isEmpty()) return false;
        // Samsung top di gamma: Galaxy S/Z e codici SM-S…, SM-F9… (Fold/Flip)
        if (containsAny(d, "galaxy s", "galaxy z", "sm-s", "sm-f9")) return true;
        // Google Pixel (la serie "a" è già stata esclusa come fascia media)
        if (d.contains("pixel")) return true;
        // Xiaomi top di gamma (non Redmi), Poco F, OnePlus numerati, gaming phone
        if (containsAny(d, "xiaomi 1", "mi 1", "poco f", "rog phone",
                "redmagic", "xperia 1", "xperia 5", "honor magic",
                "find x", "zenfone")) return true;
        if (d.contains("oneplus") && !d.contains("nord")) return true;
        return false;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) if (haystack.contains(n)) return true;
        return false;
    }
}
