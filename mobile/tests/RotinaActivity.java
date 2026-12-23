package br.com.rotina.android;

import java.nio.file.*;
import java.util.Arrays;

/** Testa a mesma assinatura JNI da Activity em uma JVM com arquivos descartáveis. */
public class RotinaActivity {
    private static native String dispatch(String db, String cache, String command, String fields);
    static String db,cache;
    static String event(String cmd,String values,String expected) {
        String result=dispatch(db,cache,cmd,values);
        if (!result.contains(expected) || result.contains("\"error\":")) throw new AssertionError(cmd+" "+result);
        return result;
    }
    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        Path root=Paths.get(args[1]);
        cache=root.resolve("cache").toString();
        db=root.resolve("db/rotina.db").toString();
        event("view","{}","Agenda");
        if (args.length==3) {
            event("view","{}","Revisão do dia ☀");
            event("tab:2","{}","Leitura às 14h");
            System.out.println("JNI · dados reabertos em outro processo.");
            return;
        }
        event("newcat","{}","Categoria");
        event("save","{\"name\":\"Livros\",\"color\":\"#123456\"}","Agenda");
        event("notes","{\"notes\":\"Revisão do dia ☀\"}","Revisão do dia ☀");
        event("tab:1","{}","Organogramas");
        event("plan","{\"q1\":\"1:30\"}","salvas");
        event("tab:2","{}","Checklist");
        event("newtask:1","{}","Tarefa");
        event("save","{\"name\":\"Leitura às 14h\",\"duration\":\"90\",\"cat\":1,\"icon\":1}","Leitura às 14h");
        event("tab:7","{}","Leitura às 14h");
        event("pdf","{}","\"draw\"");
        event("tab:0","{}","Revisão do dia ☀");
        event("notes","{\"notes\":\"Revisão do dia\"}","Revisão do dia");
        event("tab:7","{}","Leitura às 14h");
        event("pdf","{}","document");
        try (java.util.stream.Stream<Path> paths=Files.list(Paths.get(cache))) {
            Path pdf=paths.filter(p -> p.toString().endsWith(".pdf")).findFirst().orElseThrow();
            if(!Arrays.equals(Arrays.copyOf(Files.readAllBytes(pdf),5),"%PDF-".getBytes())) throw new AssertionError();
        }
        event("tab:0","{}","Agenda");
        event("notes","{\"notes\":\"Revisão do dia ☀\"}","Revisão do dia ☀");
        System.out.println("JNI · anotação, cotas, tarefa e PDF confirmados.");
    }
}
