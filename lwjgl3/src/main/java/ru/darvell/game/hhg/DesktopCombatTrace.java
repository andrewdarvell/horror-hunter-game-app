package ru.darvell.game.hhg;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import ru.darvell.game.hhg.domain.tactical.TacticalAttackResult;

/** Локальный sink: отказ диска не выходит в симуляцию или presentation. */
public final class DesktopCombatTrace implements Consumer<TacticalAttackResult>, AutoCloseable {
    interface Storage {
        void createDirectories(Path directory) throws IOException;
        BufferedWriter open(Path file) throws IOException;
    }
    private static final Storage LOCAL=new Storage() {
        public void createDirectories(Path directory) throws IOException { Files.createDirectories(directory); }
        public BufferedWriter open(Path path) throws IOException {
            return Files.newBufferedWriter(path,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
        }
    };
    private final String profile;
    private final long seed;
    private final CombatDebugLog.Mode mode;
    private final Consumer<String> console;
    private BufferedWriter writer;
    private Path path;
    private boolean failed, terminal;
    private TacticalAttackResult last;

    public DesktopCombatTrace(Path directory,String profile,long seed,CombatDebugLog.Mode mode,
                              String initial,Consumer<String> console) {
        this(directory,profile,seed,mode,initial,console,LOCAL);
    }
    DesktopCombatTrace(Path directory,String profile,long seed,CombatDebugLog.Mode mode,
                       String initial,Consumer<String> console,Storage storage) {
        this.profile=profile; this.seed=seed; this.mode=mode; this.console=console;
        try {
            storage.createDirectories(directory);
            for(;;) {
                path=directory.resolve(Instant.now().toString().replace(':','-')+"-"+profile+"-"+seed+"-"+UUID.randomUUID()+".trace").toAbsolutePath().normalize();
                try {
                    writer=storage.open(path);
                    break;
                } catch(java.nio.file.FileAlreadyExistsException collision) { /* выбрать новое имя */ }
            }
            writer.write("TRACE "+profile+" seed="+seed+"\n"+initial+"\n");
            writer.flush();
            console.accept("TRACE файл "+path+"\n");
        } catch(IOException | SecurityException error) { fail(error); }
    }
    private void fail(Exception error) {
        if(!failed) console.accept("TRACE недоступен/неполон "+path+" · "+error+"\n");
        failed=true;
        if(writer!=null) {
            try { writer.close(); } catch(IOException | SecurityException ignored) { }
            writer=null;
        }
    }
    public void modeChanged(String text) {
        if(writer!=null && !terminal) try {
            writer.write("MODE "+text+"\n"); writer.flush();
        } catch(IOException | SecurityException error) { fail(error); }
    }
    @Override public void accept(TacticalAttackResult result) {
        if(!result.isAccepted() || result==last || terminal) return;
        last=result;
        String trace=CombatDebugLog.format(profile,seed,result);
        if(writer!=null) try { writer.write(trace); writer.flush(); }
            catch(IOException | SecurityException error) { fail(error); }
        if(result.isHunterDefeated() || result.isCreatureDefeated()) { terminal=true; close(); }
        console.accept(failed?trace:CombatDebugLog.format(profile,seed,result,mode));
    }
    public Path getPath() { return path; }
    @Override public void close() {
        if(writer!=null) {
            try { writer.close(); writer=null; } catch(IOException | SecurityException error) { fail(error); }
        }
    }
}
