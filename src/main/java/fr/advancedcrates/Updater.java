package fr.advancedcrates;
import com.google.gson.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.security.*;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;

final class Updater {
 private final JavaPlugin p; private final AtomicBoolean running=new AtomicBoolean();
 private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
 Updater(JavaPlugin p){this.p=p;}
 private byte[] get(String url,int max)throws Exception{var req=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60)).header("User-Agent","AdvancedCrates").build();var res=http.send(req,HttpResponse.BodyHandlers.ofInputStream());try(var in=res.body()){if(res.statusCode()!=200)throw new IllegalStateException("HTTP "+res.statusCode());byte[] b=in.readNBytes(max+1);if(b.length>max)throw new IllegalStateException("Fichier trop volumineux");return b;}}
 private String asset(JsonObject release,String name,String repo){for(JsonElement e:release.getAsJsonArray("assets")){var a=e.getAsJsonObject();if(a.get("name").getAsString().equals(name)){String url=a.get("browser_download_url").getAsString();if(!url.startsWith("https://github.com/"+repo+"/releases/download/"))throw new IllegalArgumentException("URL inattendue");return url;}}throw new IllegalArgumentException("Asset absent : "+name);}
 private int compare(String a,String b){String[] x=a.replaceFirst("^v","").split("\\."),y=b.replaceFirst("^v","").replaceFirst("-SNAPSHOT$","").split("\\.");if(x.length!=3||y.length!=3)throw new IllegalArgumentException("Version invalide");for(int i=0;i<3;i++){int c=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(c!=0)return c;}return 0;}
 void check(CommandSender sender,boolean install){String repo=p.getConfig().getString("updates.repository","");if(!repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")){report(sender,"Configure updates.repository.");return;}if(!running.compareAndSet(false,true))return;String current=p.getPluginMeta().getVersion();Bukkit.getScheduler().runTaskAsynchronously(p,()->{try{JsonObject r=JsonParser.parseString(new String(get("https://api.github.com/repos/"+repo+"/releases/latest",2000000),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();String tag=r.get("tag_name").getAsString();if(!tag.matches("v?[0-9]+\\.[0-9]+\\.[0-9]+"))throw new IllegalArgumentException("Tag non stable");if(compare(tag,current)<0||(compare(tag,current)==0&&!current.endsWith("-SNAPSHOT"))){report(sender,"Plugin à jour.");return;}if(!install){report(sender,"Version disponible : "+tag+". /ac update install");return;}byte[] jar=get(asset(r,"AdvancedCrates.jar",repo),20000000);String expected=new String(get(asset(r,"AdvancedCrates.jar.sha256",repo),1024)).trim();String actual=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar));if(!actual.equalsIgnoreCase(expected))throw new IllegalStateException("SHA-256 incorrect");Path dir=p.getDataFolder().toPath().getParent().resolve("update");Files.createDirectories(dir);Path tmp=Files.createTempFile(dir,"ac-",".tmp");Files.write(tmp,jar);Files.move(tmp,dir.resolve("AdvancedCrates.jar"),StandardCopyOption.REPLACE_EXISTING);report(sender,"Version "+tag+" préparée pour le redémarrage.");}catch(Exception e){report(sender,"Mise à jour impossible : "+e.getMessage());}finally{running.set(false);}});}
 private void report(CommandSender s,String m){p.getLogger().info(m);if(s!=null&&p.isEnabled())Bukkit.getScheduler().runTask(p,()->s.sendMessage(Component.text("[AdvancedCrates] "+m)));}
}
