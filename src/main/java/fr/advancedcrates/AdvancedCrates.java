package fr.advancedcrates;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.block.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;

public final class AdvancedCrates extends JavaPlugin implements Listener, TabCompleter {
 private YamlConfiguration data; private File file; private boolean healthy=true;
 private final Set<UUID> busy=new HashSet<>();
 private final Set<UUID> packed=new HashSet<>();
 private final List<UUID> displays=new ArrayList<>();
 private Updater updater;
 private final Map<String,YamlConfiguration> crates=new LinkedHashMap<>();
 private File crateDir;
 private NamespacedKey keyTag,crateTag;
 private YamlConfiguration messages;
 private static final String[] USER={"list","keys","preview","open","daily","rewards","history","stats","pack"};
 private static final String[] ADMIN={"give","givecrate","givephysical","admin","create","delete","givekey","giveall","setlocation","removelocation","addreward","clearrewards","animation","reload","backup","update","debug"};
 @Override public void onEnable(){saveDefaultConfig(); keyTag=new NamespacedKey(this,"key"); crateTag=new NamespacedKey(this,"crate"); crateDir=new File(getDataFolder(),"crates"); crateDir.mkdirs(); loadCrates(); file=new File(getDataFolder(),"data.yml"); data=new YamlConfiguration(); try {if(file.exists())data.load(file);}catch(Exception e){getLogger().severe("Données illisibles: "+e);getServer().getPluginManager().disablePlugin(this);return;} getServer().getPluginManager().registerEvents(this,this); Objects.requireNonNull(getCommand("ac")).setTabCompleter(this); updater=new Updater(this); refreshDisplays(); long interval=Math.max(5,getConfig().getLong("updates.interval-minutes",60))*1200L; getServer().getScheduler().runTaskTimer(this,()->{if(getConfig().getBoolean("updates.automatic"))updater.check(null,true);},100,interval); }
 @Override public void onDisable(){clearDisplays();}
 private boolean save(){try{Path target=file.toPath();Path tmp=target.resolveSibling("data.yml.tmp");data.save(tmp.toFile());try{Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}return true;}catch(Exception e){healthy=false;getLogger().severe("Stockage arrêté: "+e);return false;}}
 private String base(Player p){return "players."+p.getUniqueId()+".";}
 private Set<String> ids(){return crates.keySet();}
 private void loadCrates(){
  File mf=new File(getDataFolder(),"messages.yml"); if(!mf.exists())saveResource("messages.yml",false); messages=YamlConfiguration.loadConfiguration(mf);
  File[] files=crateDir.listFiles((d,n)->n.endsWith(".yml")); 
  if(files!=null&&files.length==0){for(String id:List.of("common","rare","epic","legendary"))saveResource("crates/"+id+".yml",false);}
  crates.clear(); files=crateDir.listFiles((d,n)->n.endsWith(".yml")); if(files!=null)for(File f:files){String id=f.getName().replaceFirst("\\.yml$",""); if(id.matches("[a-z0-9_-]{1,32}")){try{YamlConfiguration y=new YamlConfiguration();y.load(f);crates.put(id,y);}catch(Exception e){getLogger().warning("Caisse invalide "+id+": "+e.getMessage());}}}
 }
 private YamlConfiguration cfg(String id){return Objects.requireNonNull(crates.get(id),"Caisse inconnue: "+id);}
 private void saveCrate(String id)throws IOException{cfg(id).save(new File(crateDir,id+".yml"));}
 private Component styled(String s){return MiniMessage.miniMessage().deserialize(s);}
 private void announce(Player p,String id){String mode=cfg(id).getString("message.scope","PLAYER");String t=cfg(id).getString("message.text","").replace("{player}",p.getName()).replace("{crate}",id);if(!t.isBlank()){if(mode.equalsIgnoreCase("GLOBAL"))Bukkit.broadcast(styled(t));else if(mode.equalsIgnoreCase("PLAYER"))p.sendMessage(styled(t));}}
 private ItemStack token(String id,boolean key){ItemStack i=new ItemStack(key?Material.TRIPWIRE_HOOK:Material.CHEST);ItemMeta m=i.getItemMeta();m.displayName(styled(cfg(id).getString(key?"key.name":"name",id)));m.getPersistentDataContainer().set(key?keyTag:crateTag,PersistentDataType.STRING,id);if(!key){String model=cfg(id).getString("model","");if(Set.of("common","rare","epic","legendary").contains(model))m.setItemModel(new NamespacedKey(this,model));}i.setItemMeta(m);return i;}
 private int physical(Player p,String id){int n=0;for(ItemStack i:p.getInventory().getStorageContents())if(i!=null&&i.hasItemMeta()&&id.equals(i.getItemMeta().getPersistentDataContainer().get(keyTag,PersistentDataType.STRING)))n+=i.getAmount();return n;}
 private boolean consumePhysical(Player p,String id){ItemStack[] a=p.getInventory().getStorageContents();for(int j=0;j<a.length;j++){ItemStack i=a[j];if(i!=null&&i.hasItemMeta()&&id.equals(i.getItemMeta().getPersistentDataContainer().get(keyTag,PersistentDataType.STRING))){if(i.getAmount()==1)a[j]=null;else i.setAmount(i.getAmount()-1);p.getInventory().setStorageContents(a);return true;}}return false;}
 private boolean giveToken(Player p,String id,boolean key,int n){ItemStack i=token(id,key);int free=0;for(ItemStack x:p.getInventory().getStorageContents()){if(x==null||x.getType().isAir())free+=i.getMaxStackSize();else if(x.isSimilar(i))free+=i.getMaxStackSize()-x.getAmount();}if(free<n)return false;while(n>0){int k=Math.min(n,i.getMaxStackSize());ItemStack x=i.clone();x.setAmount(k);p.getInventory().addItem(x);n-=k;}return true;}
 @EventHandler(ignoreCancelled=true) public void place(BlockPlaceEvent e){ItemStack i=e.getItemInHand();if(!i.hasItemMeta())return;String id=i.getItemMeta().getPersistentDataContainer().get(crateTag,PersistentDataType.STRING);if(id==null)return;if(!valid(id)||!healthy||!e.getPlayer().hasPermission("advancedcrates.admin")){e.setCancelled(true);msg(e.getPlayer(),"Placement non autorisé.");return;}data.set("locations."+at(e.getBlockPlaced().getLocation()),id);if(!save()){e.setCancelled(true);return;}refreshDisplays();}
 
 private String c(String id){return "crates."+id+".";}
 private boolean valid(String id){return id.matches("[a-z0-9_-]{1,32}")&&ids().contains(id);}
 private void msg(CommandSender p,String s){p.sendMessage(styled(messages.getString("prefix","<gold>[AdvancedCrates]</gold> ")).append(Component.text(s)));}
 private int keys(Player p,String id){return data.getInt(base(p)+"keys."+id);}
 private boolean grant(Player p,String id,int n){String path=base(p)+"keys."+id;long total=(long)keys(p,id)+n;if(total>1000000||!healthy)return false;data.set(path,(int)total);return save();}
 private List<ItemStack> rewards(String id){List<ItemStack> out=new ArrayList<>();for(String r:cfg(id).getStringList("rewards")){String[] a=r.split(":");try{Material m=Material.valueOf(a[0]);int n=Integer.parseInt(a[1]);if(!m.isItem()||m.isAir()||n<1||n>m.getMaxStackSize())throw new IllegalArgumentException();out.add(new ItemStack(m,n));}catch(Exception e){throw new IllegalArgumentException("Récompense invalide: "+r);}}return out;}
 private ItemStack icon(String id,boolean custom){ItemStack i=new ItemStack(Material.CHEST);ItemMeta m=i.getItemMeta();m.displayName(Component.text(cfg(id).getString("name",id)));String model=cfg(id).getString("model","");if(custom&&Set.of("common","rare","epic","legendary").contains(model))m.setItemModel(new NamespacedKey(this,model));i.setItemMeta(m);return i;}
 private boolean allowed(Player p,String id){String perm=cfg(id).getString("permission","");return p.hasPermission("advancedcrates.use")&&(perm.isBlank()||p.hasPermission(perm));}
 private void open(Player p,String id){if(!healthy||!allowed(p,id)||busy.contains(p.getUniqueId())){msg(p,"Ouverture indisponible.");return;}boolean usePhysical=keys(p,id)<1;if(usePhysical&&physical(p,id)<1){msg(p,"Il te faut une clé gratuite.");return;}String b=base(p);long now=System.currentTimeMillis();if(now-data.getLong(b+"last."+id)<Math.max(0,cfg(id).getLong("cooldown-seconds"))*1000){msg(p,"Délai de récupération actif.");return;}List<ItemStack> items=rewards(id);if(items.isEmpty()&&cfg(id).getStringList("reward-commands").isEmpty()){msg(p,"Caisse vide.");return;}List<ItemStack> pending=pending(p);if(pending.size()+items.size()>256){msg(p,"Récupère tes récompenses avant de continuer.");return;}pending.addAll(items);data.set(b+"pending",pending);if(!usePhysical)data.set(b+"keys."+id,keys(p,id)-1);data.set(b+"last."+id,now);data.set(b+"count",data.getLong(b+"count")+1);List<String> h=data.getStringList(b+"history");h.add(Instant.now()+" : "+id);if(h.size()>100)h.removeFirst();data.set(b+"history",h);if(!save()){msg(p,"Erreur de stockage, contacte un administrateur.");return;}if(usePhysical){consumePhysical(p,id);p.saveData();} for(String command:cfg(id).getStringList("reward-commands")){String commandLine=command.replace("{player}",p.getName()).replace("{crate}",id);if(!commandLine.isBlank())Bukkit.dispatchCommand(Bukkit.getConsoleSender(),commandLine);} announce(p,id);String animation=cfg(id).getString("animation","instant");if(animation.equals("instant")){msg(p,"Récompenses disponibles : /ac rewards");return;}busy.add(p.getUniqueId());Location center=p.getLocation().add(0,1,0);new org.bukkit.scheduler.BukkitRunnable(){int t=0;public void run(){if(!p.isOnline()||t>=30){busy.remove(p.getUniqueId());if(p.isOnline())msg(p,"Récompenses disponibles : /ac rewards");cancel();return;}double a=t*0.35;Location at=center.clone().add(Math.cos(a),animation.equals("cinematic")?t/20.0:0,Math.sin(a));p.spawnParticle(animation.equals("mystic")?Particle.END_ROD:Particle.HAPPY_VILLAGER,at,4,0.1,0.1,0.1,0);if(t%10==0)p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_CHIME,0.6f,1f+t/30f);t++;}}.runTaskTimer(this,0,2);}
 private List<ItemStack> pending(Player p){List<ItemStack> out=new ArrayList<>();List<?> list=data.getList(base(p)+"pending",List.of());for(Object i:list)if(i instanceof ItemStack s)out.add(s.clone());return out;}
 private void claim(Player p){if(!healthy||busy.contains(p.getUniqueId()))return;List<ItemStack> items=pending(p);if(items.isEmpty()){msg(p,"Aucune récompense en attente.");return;}int free=0;for(ItemStack i:p.getInventory().getStorageContents())if(i==null||i.getType().isAir())free++;if(free<items.size()){msg(p,"Libère "+items.size()+" emplacements.");return;}
 data.set(base(p)+"pending",List.of());if(!save()){msg(p,"Erreur de stockage.");return;}for(ItemStack i:items)p.getInventory().addItem(i);p.saveData();msg(p,"Récompenses récupérées.");}
 private static final class Menu implements InventoryHolder {final String mode; final Map<Integer,String> slots=new HashMap<>();Inventory inv;Menu(String mode){this.mode=mode;}public Inventory getInventory(){return inv;}}
 private void menu(Player p,String mode,String id){Menu h=new Menu(mode);h.inv=Bukkit.createInventory(h,54,Component.text("AdvancedCrates — "+mode));int n=0;if(mode.equals("preview")){for(ItemStack i:rewards(id)){if(n>=54)break;h.inv.setItem(n++,i);}}else{for(String x:ids()){if(n>=54)break;h.slots.put(n,x);ItemStack i=icon(x,packed.contains(p.getUniqueId())); ItemMeta meta=i.getItemMeta();meta.lore(List.of(Component.text("Clés virtuelles : "+keys(p,x)),Component.text("Clés physiques : "+physical(p,x)),Component.text("Clic droit : ouvrir / gauche : aperçu")));i.setItemMeta(meta);h.inv.setItem(n++,i);}}p.openInventory(h.inv);}
 @EventHandler public void click(InventoryClickEvent e){if(!(e.getView().getTopInventory().getHolder() instanceof Menu m))return;e.setCancelled(true);if(!(e.getWhoClicked() instanceof Player p)||e.getRawSlot()<0||e.getRawSlot()>=54)return;String id=m.slots.get(e.getRawSlot());if(id==null||!valid(id))return;if(m.mode.equals("admin")&&p.hasPermission("advancedcrates.admin")){Bukkit.getScheduler().runTask(this, () -> p.closeInventory());msg(p,"/ac addreward "+id+" MATERIAL quantité | /ac animation "+id+" instant | /ac setlocation "+id);return;}if((m.mode.equals("list")||m.mode.equals("keys"))&&allowed(p,id)){boolean right=e.isRightClick();Bukkit.getScheduler().runTask(this,()->{if(!p.isOnline()||!valid(id)||!allowed(p,id))return;if(right){p.closeInventory();open(p,id);}else menu(p,"preview",id);});}}
 @EventHandler public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Menu)e.setCancelled(true);}
 private void sendPack(Player p){String url=getConfig().getString("pack.url","");String hash=getConfig().getString("pack.sha1","");if(url.startsWith("https://")&&hash.matches("[a-fA-F0-9]{40}"))p.setResourcePack(url,HexFormat.of().parseHex(hash));else msg(p,"Pack non configuré (textures vanilla).");}
 @EventHandler public void join(PlayerJoinEvent e){if(getConfig().getBoolean("pack.auto-send")&&!getConfig().getString("pack.url","").isBlank())Bukkit.getScheduler().runTaskLater(this,()->{if(e.getPlayer().isOnline())sendPack(e.getPlayer());},40);}
 @EventHandler public void packStatus(PlayerResourcePackStatusEvent e){if(e.getStatus()==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)packed.add(e.getPlayer().getUniqueId());else packed.remove(e.getPlayer().getUniqueId());}
 @EventHandler public void quit(PlayerQuitEvent e){packed.remove(e.getPlayer().getUniqueId());}
 private String at(Location l){return l.getWorld().getUID()+"_"+l.getBlockX()+"_"+l.getBlockY()+"_"+l.getBlockZ();}
 @EventHandler public void interact(PlayerInteractEvent e){if(e.getClickedBlock()==null||e.getHand()!=EquipmentSlot.HAND)return;String id=data.getString("locations."+at(e.getClickedBlock().getLocation()));if(id==null||!valid(id))return;e.setCancelled(true);if(e.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK){if(e.getPlayer().isSneaking())open(e.getPlayer(),id);else if(allowed(e.getPlayer(),id))menu(e.getPlayer(),"preview",id);}}
 @EventHandler public void breakBlock(BlockBreakEvent e){if(data.contains("locations."+at(e.getBlock().getLocation()))){e.setCancelled(true);msg(e.getPlayer(),"Utilise /ac removelocation avant de casser.");}}
 private void clearDisplays(){for(UUID u:displays){Entity e=Bukkit.getEntity(u);if(e!=null)e.remove();}displays.clear();}
 private void refreshDisplays(){clearDisplays();ConfigurationSection s=data.getConfigurationSection("locations");if(s==null)return;for(String k:s.getKeys(false)){try{String[] a=k.split("_");World w=Bukkit.getWorld(UUID.fromString(a[0]));String id=s.getString(k);if(w==null||!valid(id))continue;Location l=new Location(w,Integer.parseInt(a[1])+0.5,Integer.parseInt(a[2])+1.35,Integer.parseInt(a[3])+0.5);if(!w.isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4))continue;TextDisplay d=w.spawn(l,TextDisplay.class,x->{x.text(styled(String.join("\n",cfg(id).getStringList("hologram.lines"))));x.setBillboard(Display.Billboard.CENTER);x.setPersistent(false);});displays.add(d.getUniqueId());}catch(Exception ex){getLogger().warning("Emplacement invalide: "+k);}}}
 @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] a){try{String sub=a.length==0?"list":a[0].toLowerCase(Locale.ROOT);boolean admin=Arrays.asList(ADMIN).contains(sub);if(admin&&!s.hasPermission("advancedcrates.admin")){msg(s,"Permission refusée.");return true;}if(!admin&&!s.hasPermission("advancedcrates.use")){msg(s,"Permission refusée.");return true;}if(!healthy&&!Set.of("debug","backup","update").contains(sub)){msg(s,"Stockage indisponible; redémarrage requis.");return true;}Player p=s instanceof Player x?x:null;String id=a.length>1?a[1]:"";switch(sub){
 case "list","admin"->{if(p!=null)menu(p,sub,"");else msg(s,String.join(", ",ids()));}
 case "keys"->{if(p!=null)menu(p,"keys","");else msg(s,"Commande en jeu.");}
 case "preview"->{if(p!=null&&valid(id)&&allowed(p,id))menu(p,"preview",id);}
 case "open"->{if(p!=null&&valid(id))open(p,id);}
 case "daily"->{if(p==null||!valid(id)||!allowed(p,id)||!cfg(id).getBoolean("daily"))break;String path=base(p)+"daily."+id;String today=LocalDate.now(ZoneOffset.UTC).toString();if(today.equals(data.getString(path))){msg(p,"Déjà récupérée aujourd'hui (UTC).");break;}if(keys(p,id)>=1000000)break;data.set(path,today);if(grant(p,id,1))msg(p,"Clé quotidienne enregistrée.");}
 case "rewards"->{if(p!=null)claim(p);}
 case "history"->{if(p!=null)data.getStringList(base(p)+"history").forEach(x->msg(p,x));}
 case "stats"->{if(p!=null)msg(p,"Ouvertures : "+data.getLong(base(p)+"count"));}
 case "pack"->{if(p!=null)sendPack(p);}
 case "create"->{if(!id.matches("[a-z0-9_-]{1,32}")||valid(id)){msg(s,"Identifiant invalide ou existant.");break;}YamlConfiguration y=new YamlConfiguration();y.set("name",id);y.set("animation","instant");y.set("rewards",List.of("BREAD:1"));crates.put(id,y);saveCrate(id);msg(s,"Caisse créée.");}
 case "delete"->{if(valid(id)){Files.deleteIfExists(new File(crateDir,id+".yml").toPath());crates.remove(id);refreshDisplays();msg(s,"Caisse supprimée; anciennes clés conservées.");}}
 case "give","givecrate","givephysical"->{if(a.length!=4||!valid(id)){msg(s,"Usage : /ac "+sub+" <caisse> <joueur> <quantité>");break;}Player target=Bukkit.getPlayerExact(a[2]);int n=Integer.parseInt(a[3]);if(target==null||n<1||n>576){msg(s,"Joueur absent ou quantité invalide.");break;}boolean ok=sub.equals("give")?grant(target,id,n):giveToken(target,id,sub.equals("givephysical"),n);msg(s,ok?"Distribution réussie.":"Distribution impossible (inventaire plein ou stockage).");if(ok)msg(target,"Tu as reçu "+n+" "+id);}
 case "givekey","giveall"->{if(!valid(id))break;int n=Integer.parseInt(a[sub.equals("givekey")?3:2]);if(n<1||n>10000)throw new IllegalArgumentException("Quantité 1–10000");if(sub.equals("giveall")){int count=0;for(Player target:Bukkit.getOnlinePlayers())if(grant(target,id,n))count++;msg(s,"Clés distribuées à "+count+" joueurs.");}else{Player target=Bukkit.getPlayerExact(a[2]);if(target!=null&&grant(target,id,n))msg(s,"Clés distribuées.");}}
 case "setlocation","removelocation"->{if(p==null)break;var block=p.getTargetBlockExact(6);if(block==null)break;if(sub.equals("setlocation")&&!valid(id))break;data.set("locations."+at(block.getLocation()),sub.equals("setlocation")?id:null);if(save()){refreshDisplays();msg(s,"Emplacement enregistré.");}}
 case "addreward"->{if(!valid(id))break;Material m=Material.valueOf(a[2].toUpperCase(Locale.ROOT));int n=Integer.parseInt(a[3]);if(!m.isItem()||m.isAir()||n<1||n>m.getMaxStackSize())throw new IllegalArgumentException("Objet ou quantité invalide.");List<String> r=cfg(id).getStringList("rewards");if(r.size()>=54)throw new IllegalArgumentException("Maximum 54 récompenses.");r.add(m.name()+":"+n);cfg(id).set("rewards",r);saveCrate(id);msg(s,"Récompense ajoutée.");}
 case "clearrewards"->{if(valid(id)){cfg(id).set("rewards",List.of());saveCrate(id);}}
 case "animation"->{if(valid(id)&&Set.of("instant","orbital","cinematic","mystic").contains(a[2])){cfg(id).set("animation",a[2]);saveCrate(id);msg(s,"Animation enregistrée.");}}
 case "reload"->{reloadConfig();loadCrates();refreshDisplays();msg(s,"Configuration rechargée.");}
 case "backup"->{Path dir=getDataFolder().toPath().resolve("backups").resolve(Long.toString(System.currentTimeMillis()));Files.createDirectories(dir);for(String f:List.of("data.yml","config.yml")){Path src=getDataFolder().toPath().resolve(f);if(Files.exists(src))Files.copy(src,dir.resolve(f));}msg(s,"Sauvegarde créée.");}
 case "update"->{updater.check(s,a.length>1&&a[1].equals("install"));}
 case "debug"->msg(s,"Version "+getPluginMeta().getVersion()+", stockage="+healthy+", caisses="+ids().size());
 default->msg(s,String.join(", ",USER)+(s.hasPermission("advancedcrates.admin")?" | "+String.join(", ",ADMIN):""));
 }}catch(Exception ex){msg(s,"Arguments invalides ou erreur : "+ex.getMessage());}return true;}
 @Override public List<String> onTabComplete(CommandSender s,Command cmd,String alias,String[] a){List<String> opts=new ArrayList<>();if(a.length==1){opts.addAll(Arrays.asList(USER));if(s.hasPermission("advancedcrates.admin"))opts.addAll(Arrays.asList(ADMIN));}else if(a.length==2){if(a[0].equals("update"))opts.add("install");else opts.addAll(ids());}else if(a.length==3&&a[0].equals("givekey"))for(Player p:Bukkit.getOnlinePlayers())opts.add(p.getName());else if(a.length==3&&a[0].equals("animation"))opts.addAll(List.of("instant","orbital","cinematic","mystic"));String prefix=a[a.length-1].toLowerCase(Locale.ROOT);return opts.stream().filter(x->x.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();}
}
