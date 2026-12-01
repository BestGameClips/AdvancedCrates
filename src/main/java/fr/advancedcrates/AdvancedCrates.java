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
 private final Map<String,UUID> models=new HashMap<>();
 private final Map<String,UUID> lids=new HashMap<>();
 private final Map<String,UUID> labels=new HashMap<>();
 private final Set<String> opening=new HashSet<>();
 private Updater updater;
 private final Map<String,YamlConfiguration> crates=new LinkedHashMap<>();
 private File crateDir;
 private NamespacedKey keyTag,crateTag;
 private YamlConfiguration messages;
 private static final String[] USER={"home","list","keys","preview","open","daily","rewards","history","stats","pack"};
 private static final String[] ADMIN={"give","givecrate","givephysical","admin","create","delete","givekey","giveall","setlocation","removelocation","addreward","clearrewards","animation","reload","backup","update","updates","effects","debug"};
 @Override public void onEnable(){saveDefaultConfig(); getConfig().options().copyDefaults(true);saveConfig(); keyTag=new NamespacedKey(this,"key"); crateTag=new NamespacedKey(this,"crate"); crateDir=new File(getDataFolder(),"crates"); crateDir.mkdirs(); loadCrates(); file=new File(getDataFolder(),"data.yml"); data=new YamlConfiguration(); try {if(file.exists())data.load(file);}catch(Exception e){getLogger().severe("Données illisibles: "+e);getServer().getPluginManager().disablePlugin(this);return;} getServer().getPluginManager().registerEvents(this,this); Objects.requireNonNull(getCommand("ac")).setTabCompleter(this); updater=new Updater(this); refreshDisplays(); getServer().getScheduler().runTaskTimer(this,this::idleEffects,20,10); long interval=Math.max(5,getConfig().getLong("updates.interval-minutes",60))*1200L; getServer().getScheduler().runTaskTimer(this,()->{if(getConfig().getBoolean("updates.automatic"))updater.check(null,true);},100,interval);getServer().getScheduler().runTaskTimer(this,()->{if(getConfig().getBoolean("pack.automatic-update",false))updater.pack(null,true);},1200,interval); }
 @Override public void onDisable(){clearDisplays();}
 private boolean save(){try{Path target=file.toPath();Path tmp=target.resolveSibling("data.yml.tmp");data.save(tmp.toFile());try{Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}return true;}catch(Exception e){healthy=false;getLogger().severe("Stockage arrêté: "+e);return false;}}
 private String base(Player p){return "players."+p.getUniqueId()+".";}
 private Set<String> ids(){return crates.keySet();}
 private void loadCrates(){
  File mf=new File(getDataFolder(),"messages.yml"); if(!mf.exists())saveResource("messages.yml",false); messages=YamlConfiguration.loadConfiguration(mf);
  File[] files=crateDir.listFiles((d,n)->n.endsWith(".yml")); 
  if(files!=null&&files.length==0){ConfigurationSection legacy=getConfig().getConfigurationSection("crates");if(legacy!=null&&!legacy.getKeys(false).isEmpty()){for(String id:legacy.getKeys(false)){if(!id.matches("[a-z0-9_-]{1,32}"))continue;try{YamlConfiguration migrated=new YamlConfiguration();try(var in=getResource("crates/"+id+".yml")){if(in!=null)migrated=YamlConfiguration.loadConfiguration(new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8));}ConfigurationSection old=legacy.getConfigurationSection(id);if(old!=null)for(String key:old.getKeys(true))if(!old.isConfigurationSection(key))migrated.set(key,old.get(key));migrated.save(new File(crateDir,id+".yml"));}catch(Exception ex){getLogger().warning("Migration "+id+": "+ex.getMessage());}}}else for(String id:List.of("common","rare","epic","legendary"))saveResource("crates/"+id+".yml",false);}
  crates.clear(); files=crateDir.listFiles((d,n)->n.endsWith(".yml")); if(files!=null)for(File f:files){String id=f.getName().replaceFirst("\\.yml$",""); if(id.matches("[a-z0-9_-]{1,32}")){try{YamlConfiguration y=new YamlConfiguration();y.load(f);try(var in=getResource("crates/"+id+".yml")){if(in!=null){YamlConfiguration defaults=YamlConfiguration.loadConfiguration(new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8));y.setDefaults(defaults);y.options().copyDefaults(true);}}crates.put(id,y);}catch(Exception e){getLogger().warning("Caisse invalide "+id+": "+e.getMessage());}}}
 }
 private YamlConfiguration cfg(String id){return Objects.requireNonNull(crates.get(id),"Caisse inconnue: "+id);}
 private void saveCrate(String id)throws IOException{cfg(id).save(new File(crateDir,id+".yml"));}
 private Component styled(String s){return MiniMessage.miniMessage().deserialize(s);}
 private void announce(Player p,String id){String mode=cfg(id).getString("message.scope","PLAYER");String t=cfg(id).getString("message.text","").replace("{player}",p.getName()).replace("{crate}",id);if(!t.isBlank()){if(mode.equalsIgnoreCase("GLOBAL"))Bukkit.broadcast(styled(t));else if(mode.equalsIgnoreCase("PLAYER"))p.sendMessage(styled(t));}}
 private ItemStack token(String id,boolean key){ItemStack i=new ItemStack(key?Material.TRIPWIRE_HOOK:Material.CHEST);ItemMeta m=i.getItemMeta();m.displayName(styled(cfg(id).getString(key?"key.name":"name",id)));m.getPersistentDataContainer().set(key?keyTag:crateTag,PersistentDataType.STRING,id);String model=cfg(id).getString(key?"key.model":"model",key?"key_"+id:id);NamespacedKey mk=NamespacedKey.fromString(model.contains(":")?model:"advancedcrates:"+model);if(mk!=null)m.setItemModel(mk);m.lore(cfg(id).getStringList(key?"key.lore":"lore").stream().map(this::styled).toList());i.setItemMeta(m);return i;}
 private int physical(Player p,String id){int n=0;for(ItemStack i:p.getInventory().getStorageContents())if(i!=null&&i.hasItemMeta()&&id.equals(i.getItemMeta().getPersistentDataContainer().get(keyTag,PersistentDataType.STRING)))n+=i.getAmount();return n;}
 private boolean consumePhysical(Player p,String id){ItemStack[] a=p.getInventory().getStorageContents();for(int j=0;j<a.length;j++){ItemStack i=a[j];if(i!=null&&i.hasItemMeta()&&id.equals(i.getItemMeta().getPersistentDataContainer().get(keyTag,PersistentDataType.STRING))){if(i.getAmount()==1)a[j]=null;else i.setAmount(i.getAmount()-1);p.getInventory().setStorageContents(a);return true;}}return false;}
 private boolean giveToken(Player p,String id,boolean key,int n){ItemStack i=token(id,key);int free=0;for(ItemStack x:p.getInventory().getStorageContents()){if(x==null||x.getType().isAir())free+=i.getMaxStackSize();else if(x.isSimilar(i))free+=i.getMaxStackSize()-x.getAmount();}if(free<n)return false;while(n>0){int k=Math.min(n,i.getMaxStackSize());ItemStack x=i.clone();x.setAmount(k);p.getInventory().addItem(x);n-=k;}return true;}
 @EventHandler(ignoreCancelled=true) public void place(BlockPlaceEvent e){ItemStack i=e.getItemInHand();if(!i.hasItemMeta())return;String id=i.getItemMeta().getPersistentDataContainer().get(crateTag,PersistentDataType.STRING);if(id==null)return;if(!valid(id)||!healthy||!e.getPlayer().hasPermission("advancedcrates.admin")){e.setCancelled(true);msg(e.getPlayer(),"Placement non autorisé.");return;}if(data.contains("locations."+at(e.getBlockPlaced().getLocation()))){e.setCancelled(true);return;}data.set("locations."+at(e.getBlockPlaced().getLocation()),id);data.set("custom-blocks."+at(e.getBlockPlaced().getLocation()),true);if(!save()){e.setCancelled(true);return;}Location loc=e.getBlockPlaced().getLocation();Bukkit.getScheduler().runTask(this,()->{if(data.contains("locations."+at(loc))){loc.getBlock().setType(Material.BARRIER);refreshDisplays();}});}
 
 private String c(String id){return "crates."+id+".";}
 private boolean valid(String id){return id.matches("[a-z0-9_-]{1,32}")&&ids().contains(id);}
 private void msg(CommandSender p,String s){p.sendMessage(styled(messages.getString("prefix","<gold>[AdvancedCrates]</gold> ")).append(Component.text(s)));}
 private int keys(Player p,String id){return data.getInt(base(p)+"keys."+id);}
 private boolean grant(Player p,String id,int n){String path=base(p)+"keys."+id;long total=(long)keys(p,id)+n;if(total>1000000||!healthy)return false;data.set(path,(int)total);return save();}
 private List<ItemStack> rewards(String id){List<ItemStack> out=new ArrayList<>();for(String r:cfg(id).getStringList("rewards")){String[] a=r.split(":");try{Material m=Material.valueOf(a[0]);int n=Integer.parseInt(a[1]);if(!m.isItem()||m.isAir()||n<1||n>m.getMaxStackSize())throw new IllegalArgumentException();out.add(new ItemStack(m,n));}catch(Exception e){throw new IllegalArgumentException("Récompense invalide: "+r);}}return out;}
 private ItemStack icon(String id,boolean custom){ItemStack i=new ItemStack(Material.CHEST);ItemMeta m=i.getItemMeta();m.displayName(styled(cfg(id).getString("name",id)));String model=cfg(id).getString("model",id);NamespacedKey mk=NamespacedKey.fromString(model.contains(":")?model:"advancedcrates:"+model);if(custom&&mk!=null)m.setItemModel(mk);i.setItemMeta(m);return i;}
 private boolean allowed(Player p,String id){String perm=cfg(id).getString("permission","");return p.hasPermission("advancedcrates.use")&&(perm.isBlank()||p.hasPermission(perm));}
 private void open(Player p,String id){open(p,id,false);}
 private void open(Player p,String id,boolean bulk){open(p,id,bulk,false);}
 private void open(Player p,String id,boolean bulk,boolean world){if(!healthy||!allowed(p,id)||busy.contains(p.getUniqueId())){msg(p,"Ouverture indisponible.");return;}int availableVirtual=keys(p,id),availablePhysical=physical(p,id);long available=(long)availableVirtual+availablePhysical;if(available<1){msg(p,"Il te faut une clé gratuite.");return;}String b=base(p);long now=System.currentTimeMillis();if(now-data.getLong(b+"last."+id)<Math.max(0,cfg(id).getLong("cooldown-seconds"))*1000){msg(p,"Délai de récupération actif.");return;}List<ItemStack> items=rewards(id);if(items.isEmpty()&&cfg(id).getStringList("reward-commands").isEmpty()){msg(p,"Caisse vide.");return;}List<ItemStack> pending=pending(p);int capacity=items.isEmpty()?256:(256-pending.size())/items.size();int count=(int)Math.min(bulk?available:1,Math.min(256,capacity));if(count<1){msg(p,"Récupère tes récompenses avant de continuer.");return;}int virtualUsed=Math.min(availableVirtual,count),physicalUsed=count-virtualUsed;for(int j=0;j<count;j++)for(ItemStack item:items)pending.add(item.clone());data.set(b+"pending",pending);data.set(b+"keys."+id,availableVirtual-virtualUsed);data.set(b+"last."+id,now);data.set(b+"count",data.getLong(b+"count")+count);List<String> h=data.getStringList(b+"history");h.add(Instant.now()+" : "+id+" x"+count);if(h.size()>100)h.removeFirst();data.set(b+"history",h);if(!save()){msg(p,"Erreur de stockage, contacte un administrateur.");return;}if(physicalUsed>0){for(int j=0;j<physicalUsed;j++)consumePhysical(p,id);p.saveData();} for(int j=0;j<count;j++)for(String command:cfg(id).getStringList("reward-commands")){String commandLine=command.replace("{player}",p.getName()).replace("{crate}",id);if(!commandLine.isBlank())Bukkit.dispatchCommand(Bukkit.getConsoleSender(),commandLine);} announce(p,id);if(bulk)msg(p,"Ouverture groupée : "+count+" coffres. Clés restantes : "+(available-count)+".");if(world){msg(p,"Récompenses enregistrées : /ac rewards");return;}String animation=cfg(id).getString("animation","instant");if(animation.equals("instant")){msg(p,"Récompenses disponibles : /ac rewards");return;}busy.add(p.getUniqueId());Location center=p.getLocation().add(0,1,0);new org.bukkit.scheduler.BukkitRunnable(){int t=0;public void run(){if(!p.isOnline()||t>=30){busy.remove(p.getUniqueId());if(p.isOnline())msg(p,"Récompenses disponibles : /ac rewards");cancel();return;}double a=t*0.35;Location at=center.clone().add(Math.cos(a),animation.equals("cinematic")?t/20.0:0,Math.sin(a));p.spawnParticle(animation.equals("mystic")?Particle.END_ROD:Particle.HAPPY_VILLAGER,at,4,0.1,0.1,0.1,0);if(t%10==0)p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_CHIME,0.6f,1f+t/30f);t++;}}.runTaskTimer(this,0,2);}
 private List<ItemStack> pending(Player p){List<ItemStack> out=new ArrayList<>();List<?> list=data.getList(base(p)+"pending",List.of());for(Object i:list)if(i instanceof ItemStack s)out.add(s.clone());return out;}
 private void claim(Player p){
  if(!healthy){msg(p,"Stockage indisponible.");return;}
  if(busy.contains(p.getUniqueId())){msg(p,"Patiente jusqu'à la fin de l'animation.");return;}
  List<ItemStack> items=pending(p);if(items.isEmpty()){msg(p,"Aucune récompense en attente.");return;}
  ItemStack[] original=p.getInventory().getStorageContents();
  ItemStack[] planned=Arrays.stream(original).map(i->i==null?null:i.clone()).toArray(ItemStack[]::new);
  List<ItemStack> remaining=new ArrayList<>();int delivered=0;
  for(ItemStack item:items){int left=item.getAmount();int max=Math.min(item.getMaxStackSize(),p.getInventory().getMaxStackSize());
   for(int j=0;j<planned.length&&left>0;j++){ItemStack slot=planned[j];if(slot!=null&&slot.isSimilar(item)){int n=Math.min(left,Math.max(0,max-slot.getAmount()));slot.setAmount(slot.getAmount()+n);left-=n;delivered+=n;}}
   for(int j=0;j<planned.length&&left>0;j++){if(planned[j]==null||planned[j].getType().isAir()){int n=Math.min(left,max);ItemStack stack=item.clone();stack.setAmount(n);planned[j]=stack;left-=n;delivered+=n;}}
   if(left>0){ItemStack rest=item.clone();rest.setAmount(left);remaining.add(rest);}
  }
  if(delivered==0){msg(p,"Inventaire plein. Tes récompenses restent disponibles.");return;}
  data.set(base(p)+"pending",remaining);if(!save()){data.set(base(p)+"pending",items);msg(p,"Erreur de stockage. Aucun objet distribué.");return;}
  p.getInventory().setStorageContents(planned);p.saveData();
  msg(p,delivered+" objets récupérés. "+remaining.stream().mapToInt(ItemStack::getAmount).sum()+" objets restent en attente.");
 }
 private static final class Menu implements InventoryHolder {
 final String mode,id; final int page; final Map<Integer,String> slots=new HashMap<>();Inventory inv;
 Menu(String mode,String id,int page){this.mode=mode;this.id=id;this.page=page;}public Inventory getInventory(){return inv;}
 }
 private ItemStack ui(Player p,String model,String name,Material fallback,String... lines){
 ItemStack i=new ItemStack(fallback);ItemMeta m=i.getItemMeta();m.displayName(styled(name));
 if(packed.contains(p.getUniqueId())&&getConfig().getBoolean("pack.custom-menu-icons",false))m.setItemModel(new NamespacedKey(this,"ui_"+model));
 m.lore(Arrays.stream(lines).map(this::styled).toList());i.setItemMeta(m);return i;
 }
 private void menu(Player p,String mode,String id){menu(p,mode,id,0);}
 private void menu(Player p,String mode,String id,int page){
 Menu h=new Menu(mode,id,Math.max(0,page));String heading=switch(mode){case "home"->"Accueil";case "preview"->"Trésor";case "keys"->"Mes clés";case "admin"->"Administration";case "edit"->"Gestion";case "pending"->"Récompenses";case "history"->"Historique";default->"Reliquaires";};
 h.inv=Bukkit.createInventory(h,54,styled("<gold><bold>Hystèria</bold></gold> <gray>» "+heading+"</gray>"));
 for(int j=0;j<54;j++){if(j<9||j>=45||j%9==0||j%9==8)h.inv.setItem(j,ui(p,"frame","<dark_gray> </dark_gray>",j%9==0||j%9==8?Material.ORANGE_STAINED_GLASS_PANE:Material.BROWN_STAINED_GLASS_PANE));}
 h.inv.setItem(4,ui(p,"header","<gold><bold>Hystèria • "+heading+"</bold></gold>",Material.BOOK,"<gray>Les reliquaires du royaume</gray>"));
 h.inv.setItem(49,ui(p,"back","<yellow>Retour à l'accueil</yellow>",Material.ARROW));
 if(mode.equals("home")){
 h.inv.setItem(20,ui(p,"reward","<gold>Les reliquaires</gold>",Material.CHEST,"<gray>Consulter les coffres disponibles</gray>"));
 h.inv.setItem(22,ui(p,"keys","<aqua>Mes clés</aqua>",Material.TRIPWIRE_HOOK,"<gray>Clés physiques et virtuelles</gray>"));
 h.inv.setItem(24,ui(p,"reward","<green>Mes récompenses</green>",Material.ENDER_CHEST,"<gray>"+pending(p).stream().mapToInt(ItemStack::getAmount).sum()+" objets en attente</gray>"));
 h.inv.setItem(31,ui(p,"header","<yellow>Historique</yellow>",Material.WRITABLE_BOOK,"<gray>Ouvertures : "+data.getLong(base(p)+"count")+"</gray>"));
 if(p.hasPermission("advancedcrates.admin"))h.inv.setItem(40,ui(p,"header","<red>Administration</red>",Material.COMPARATOR,"<gray>Configurer les reliquaires</gray>"));
 }else if(mode.equals("edit")&&valid(id)){
 h.inv.setItem(13,icon(id,packed.contains(p.getUniqueId())));
 h.inv.setItem(20,ui(p,"reward","<green>Récompenses</green>",Material.EMERALD,"<gray>Voir les objets configurés</gray>"));
 h.inv.setItem(22,ui(p,"header","<gold>Effets visuels</gold>",Material.AMETHYST_SHARD,"<gray>Clic : activer / désactiver</gray>","<yellow>État : "+cfg(id).getBoolean("cosmetics.enabled",true)+"</yellow>"));
 h.inv.setItem(24,ui(p,"keys","<aqua>Effets sonores</aqua>",Material.NOTE_BLOCK,"<gray>Clic : activer / désactiver</gray>","<yellow>État : "+cfg(id).getBoolean("cosmetics.sounds",true)+"</yellow>"));
 h.inv.setItem(31,ui(p,"reward","<gold>Tester les effets</gold>",Material.BLAZE_POWDER,"<gray>Vise un coffre enregistré du même type</gray>","<green>Aucune clé consommée</green>"));
 }else{
 List<Integer> positions=new ArrayList<>();for(int row=1;row<=4;row++)for(int col=1;col<=7;col++)positions.add(row*9+col);
 List<ItemStack> contents=new ArrayList<>();List<String> entries=new ArrayList<>();
 if(mode.equals("preview"))contents.addAll(rewards(id));else if(mode.equals("pending"))contents.addAll(pending(p));else if(mode.equals("history")){for(String line:data.getStringList(base(p)+"history").reversed())contents.add(ui(p,"header","<gold>Ouverture</gold>",Material.PAPER,"<gray>"+line+"</gray>"));}
 else for(String x:ids()){if(!mode.equals("admin")&&!allowed(p,x))continue;entries.add(x);ItemStack i=mode.equals("keys")?token(x,true):icon(x,packed.contains(p.getUniqueId()));ItemMeta meta=i.getItemMeta();if(mode.equals("keys")&&!packed.contains(p.getUniqueId()))meta.setItemModel(null);List<Component> lore=new ArrayList<>(cfg(x).getStringList("lore").stream().map(this::styled).toList());lore.add(styled("<dark_gray>━━━━━━━━━━━━━━</dark_gray>"));lore.add(styled("<gold>Clés virtuelles : "+keys(p,x)+"</gold>"));lore.add(styled("<aqua>Clés physiques : "+physical(p,x)+"</aqua>"));lore.add(styled("<green>"+rewards(x).size()+" récompenses garanties</green>"));lore.add(styled("<yellow>Gauche : aperçu • Droite : ouvrir</yellow>"));lore.add(styled("<gray>Maj + droite : ouverture groupée</gray>"));meta.lore(lore);i.setItemMeta(meta);contents.add(i);}
 int start=Math.min(h.page*28,Math.max(0,(contents.size()-1)/28)*28);
 for(int n=start;n<Math.min(start+28,contents.size());n++){int slot=positions.get(n-start);ItemStack item=contents.get(n).clone();if(mode.equals("preview")||mode.equals("pending")){ItemMeta m=item.getItemMeta();List<Component> lore=new ArrayList<>();if(m.lore()!=null)lore.addAll(m.lore());lore.add(styled("<green>Récompense garantie</green>"));lore.add(styled("<gray>Quantité : "+item.getAmount()+"</gray>"));m.lore(lore);item.setItemMeta(m);}h.inv.setItem(slot,item);if(!entries.isEmpty())h.slots.put(slot,entries.get(n));}
 if(start>0)h.inv.setItem(45,ui(p,"back","<yellow>Page précédente</yellow>",Material.ARROW));
 if(start+28<contents.size())h.inv.setItem(53,ui(p,"back","<yellow>Page suivante</yellow>",Material.ARROW));
 if(mode.equals("pending"))h.inv.setItem(50,ui(p,"reward","<green>Récupérer les objets</green>",Material.HOPPER,"<gray>Le surplus reste enregistré</gray>"));
 if(mode.equals("preview"))h.inv.setItem(50,ui(p,"keys","<gold>Ouvrir "+id+"</gold>",Material.TRIPWIRE_HOOK,"<gray>Clic : une ouverture</gray>","<gray>Maj + clic : plusieurs ouvertures</gray>"));
 }
 p.openInventory(h.inv);p.playSound(p.getLocation(),Sound.BLOCK_NOTE_BLOCK_CHIME,.4f,1.3f);if(packed.contains(p.getUniqueId()))p.playSound(p.getLocation(),"advancedcrates:menu",.6f,1f);
 }
 @EventHandler public void click(InventoryClickEvent e){
 if(!(e.getView().getTopInventory().getHolder() instanceof Menu m))return;e.setCancelled(true);if(!(e.getWhoClicked() instanceof Player p)||e.getRawSlot()<0||e.getRawSlot()>=54)return;
 int slot=e.getRawSlot();boolean right=e.isRightClick(),bulk=e.isShiftClick();Bukkit.getScheduler().runTask(this,()->{
 if(!p.isOnline()||p.getOpenInventory().getTopInventory().getHolder()!=m)return;
 if(slot==49){menu(p,"home","");return;}if(slot==45&&m.page>0&&m.inv.getItem(45)!=null){menu(p,m.mode,m.id,m.page-1);return;}if(slot==53&&m.inv.getItem(53)!=null&&m.inv.getItem(53).getType()==Material.ARROW){menu(p,m.mode,m.id,m.page+1);return;}
 if(m.mode.equals("home")){switch(slot){case 20->menu(p,"list","");case 22->menu(p,"keys","");case 24->menu(p,"pending","");case 31->menu(p,"history","");case 40->{if(p.hasPermission("advancedcrates.admin"))menu(p,"admin","");}}return;}
 if(m.mode.equals("pending")&&slot==50){claim(p);menu(p,"pending","");return;}
 if(m.mode.equals("preview")&&slot==50&&valid(m.id)&&allowed(p,m.id)){p.closeInventory();open(p,m.id,bulk);return;}
 if(m.mode.equals("edit")&&p.hasPermission("advancedcrates.admin")&&valid(m.id)){try{if(slot==20)menu(p,"preview",m.id);else if(slot==22||slot==24){String key=slot==22?"cosmetics.enabled":"cosmetics.sounds";cfg(m.id).set(key,!cfg(m.id).getBoolean(key,true));saveCrate(m.id);menu(p,"edit",m.id);}else if(slot==31){p.closeInventory();testEffects(p,m.id);}}catch(Exception ex){msg(p,"Erreur : "+ex.getMessage());}return;}
 String id=m.slots.get(slot);if(id==null||!valid(id))return;if(m.mode.equals("admin")&&p.hasPermission("advancedcrates.admin")){menu(p,"edit",id);return;}if(allowed(p,id)){if(right){p.closeInventory();open(p,id,bulk);}else menu(p,"preview",id);}
 });
 }
 @EventHandler public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Menu)e.setCancelled(true);}
 private void sendPack(Player p){String url=getConfig().getString("pack.url","");String hash=getConfig().getString("pack.sha1","");if(url.startsWith("https://")&&hash.matches("[a-fA-F0-9]{40}"))p.setResourcePack(url,HexFormat.of().parseHex(hash));else msg(p,"Pack non configuré (textures vanilla).");}
 @EventHandler public void join(PlayerJoinEvent e){if(getConfig().getBoolean("pack.auto-send")&&!getConfig().getString("pack.url","").isBlank())Bukkit.getScheduler().runTaskLater(this,()->{if(e.getPlayer().isOnline())sendPack(e.getPlayer());},40);}
 @EventHandler public void packStatus(PlayerResourcePackStatusEvent e){if(e.getStatus()==PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED)packed.add(e.getPlayer().getUniqueId());else packed.remove(e.getPlayer().getUniqueId());}
 @EventHandler public void quit(PlayerQuitEvent e){packed.remove(e.getPlayer().getUniqueId());}
 private String at(Location l){return l.getWorld().getUID()+"_"+l.getBlockX()+"_"+l.getBlockY()+"_"+l.getBlockZ();}
 @EventHandler public void interact(PlayerInteractEvent e){if(e.getClickedBlock()==null||e.getHand()!=EquipmentSlot.HAND)return;Location loc=e.getClickedBlock().getLocation();String k=at(loc),id=data.getString("locations."+k);if(id==null||!valid(id))return;e.setCancelled(true);Player p=e.getPlayer();if(e.getAction()==org.bukkit.event.block.Action.LEFT_CLICK_BLOCK){if(p.isSneaking()&&p.hasPermission("advancedcrates.admin")){if(opening.contains(k)){msg(p,"Animation en cours.");return;}boolean custom=data.getBoolean("custom-blocks."+k);if(custom&&!giveToken(p,id,false,1)){msg(p,"Inventaire plein.");return;}data.set("locations."+k,null);data.set("custom-blocks."+k,null);if(save()){if(custom)loc.getBlock().setType(Material.AIR);refreshDisplays();msg(p,"Caisse retirée.");}}else if(allowed(p,id))menu(p,"preview",id);}else if(e.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK){if(opening.contains(k)){msg(p,"Cette caisse est déjà en cours d'ouverture.");return;}long before=data.getLong(base(p)+"count");open(p,id,p.isSneaking(),true);if(data.getLong(base(p)+"count")>before&&healthy)worldAnimation(loc,id);}}
 @EventHandler public void breakBlock(BlockBreakEvent e){if(data.contains("locations."+at(e.getBlock().getLocation()))){e.setCancelled(true);msg(e.getPlayer(),"Maj + clic gauche pour retirer la caisse.");}}
 @EventHandler public void explode(org.bukkit.event.entity.EntityExplodeEvent e){e.blockList().removeIf(x->data.contains("locations."+at(x.getLocation())));}
 @EventHandler public void explodeBlock(BlockExplodeEvent e){e.blockList().removeIf(x->data.contains("locations."+at(x.getLocation())));}
 @EventHandler public void piston(BlockPistonExtendEvent e){if(e.getBlocks().stream().anyMatch(x->data.contains("locations."+at(x.getLocation()))))e.setCancelled(true);}
 @EventHandler public void pistonBack(BlockPistonRetractEvent e){if(e.getBlocks().stream().anyMatch(x->data.contains("locations."+at(x.getLocation()))))e.setCancelled(true);}
 @EventHandler public void chunkLoad(org.bukkit.event.world.ChunkLoadEvent e){Bukkit.getScheduler().runTask(this,()->spawnChunk(e.getChunk()));}
 @EventHandler public void chunkUnload(org.bukkit.event.world.ChunkUnloadEvent e){for(Entity x:e.getChunk().getEntities())if(displays.remove(x.getUniqueId())){models.values().remove(x.getUniqueId());lids.values().remove(x.getUniqueId());labels.values().remove(x.getUniqueId());x.remove();}}
 private void clearDisplays(){for(UUID u:displays){Entity e=Bukkit.getEntity(u);if(e!=null)e.remove();}displays.clear();models.clear();lids.clear();labels.clear();}
 private Location location(String k){try{String[] a=k.split("_");World w=Bukkit.getWorld(UUID.fromString(a[0]));return w==null?null:new Location(w,Integer.parseInt(a[1]),Integer.parseInt(a[2]),Integer.parseInt(a[3]));}catch(Exception e){return null;}}
 private void spawnChunk(Chunk chunk){ConfigurationSection s=data.getConfigurationSection("locations");if(s==null)return;for(String k:s.getKeys(false)){Location l=location(k);if(l!=null&&l.getWorld().equals(chunk.getWorld())&&(l.getBlockX()>>4)==chunk.getX()&&(l.getBlockZ()>>4)==chunk.getZ())spawnDisplay(k,l,s.getString(k));}}
 private void refreshDisplays(){clearDisplays();ConfigurationSection s=data.getConfigurationSection("locations");if(s==null)return;for(String k:s.getKeys(false)){Location l=location(k);if(l!=null&&l.getWorld().isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4))spawnDisplay(k,l,s.getString(k));}}
 private ItemStack part(String id,String suffix){ItemStack i=icon(id,true);ItemMeta m=i.getItemMeta();String model=cfg(id).getString("model",id);NamespacedKey k=NamespacedKey.fromString((model.contains(":")?model:"advancedcrates:"+model)+suffix);if(k!=null)m.setItemModel(k);i.setItemMeta(m);return i;}
 private Component hologram(String id,boolean active){List<String> lines=cfg(id).getStringList(active?"hologram.opening-lines":"hologram.lines");if(lines.isEmpty())lines=active?List.of("<gold>✦ RÉCOMPENSES ✦</gold>","<yellow>Ouverture en cours...</yellow>"):List.of("<dark_gray>━━ <gold>✦</gold> ━━</dark_gray>",cfg(id).getString("name",id),"<gray>"+rewards(id).size()+" récompenses garanties</gray>","<green>Clic droit : ouvrir</green>","<yellow>Clic gauche : aperçu</yellow>");return styled(String.join("\n",lines).replace("{count}",Integer.toString(rewards(id).size())).replace("{crate}",id));}
 private void spawnDisplay(String k,Location l,String id){if(id==null||!valid(id)||labels.containsKey(k))return;World w=l.getWorld();if(data.getBoolean("custom-blocks."+k)){Location c=l.clone().add(.5,.5,.5);ItemDisplay d=w.spawn(c,ItemDisplay.class,x->{x.setItemStack(part(id,"_body"));x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);x.setPersistent(false);});displays.add(d.getUniqueId());models.put(k,d.getUniqueId());ItemDisplay lid=w.spawn(c,ItemDisplay.class,x->{x.setItemStack(part(id,"_lid"));x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);x.setPersistent(false);x.setInterpolationDuration(2);});displays.add(lid.getUniqueId());lids.put(k,lid.getUniqueId());}TextDisplay h=w.spawn(l.clone().add(.5,1.8,.5),TextDisplay.class,x->{x.text(hologram(id,false));x.setBillboard(Display.Billboard.CENTER);x.setSeeThrough(false);x.setShadowed(true);x.setPersistent(false);x.setLineWidth(220);});displays.add(h.getUniqueId());labels.put(k,h.getUniqueId());}
 private void label(String k,String id,boolean active){UUID u=labels.get(k);if(u!=null&&Bukkit.getEntity(u) instanceof TextDisplay h&&valid(id))h.text(hologram(id,active));}
 private void lidAngle(String k,float angle){UUID u=lids.get(k);if(u==null||!(Bukkit.getEntity(u) instanceof ItemDisplay d))return;org.joml.Vector3f pivot=new org.joml.Vector3f(0,1f/16f,6f/16f);org.joml.Quaternionf q=new org.joml.Quaternionf().rotationX(-angle);org.joml.Vector3f translation=new org.joml.Vector3f(pivot).sub(q.transform(new org.joml.Vector3f(pivot)));d.setInterpolationDelay(0);d.setInterpolationDuration(2);d.setTransformation(new org.bukkit.util.Transformation(translation,q,new org.joml.Vector3f(1,1,1),new org.joml.Quaternionf()));}
 private void idleEffects(){for(String k:new ArrayList<>(labels.keySet())){if(opening.contains(k))continue;Location l=location(k);if(l==null||!l.getWorld().isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4))continue;String id=data.getString("locations."+k);if(id==null||!valid(id)||!cfg(id).getBoolean("cosmetics.enabled",true))continue;if(l.getWorld().getNearbyPlayers(l,16).isEmpty())continue;double a=System.currentTimeMillis()/650.0;for(int j=0;j<3;j++){double q=a+j*2*Math.PI/3;Location point=l.clone().add(.5+Math.cos(q)*.8,.55+.15*Math.sin(a),.5+Math.sin(q)*.8);l.getWorld().spawnParticle(Particle.DUST,point,1,0,0,0,0,new Particle.DustOptions(effectColor(id),.9f));}if(cfg(id).getBoolean("cosmetics.ambient",false)&&System.currentTimeMillis()/500%20==0)l.getWorld().playSound(l,Sound.BLOCK_AMETHYST_BLOCK_CHIME,.2f,.7f);}}
 private void testEffects(Player p,String id){var block=p.getTargetBlockExact(8);if(block==null||!id.equals(data.getString("locations."+at(block.getLocation())))){msg(p,"Vise un coffre enregistré de type "+id+".");return;}worldAnimation(block.getLocation(),id);msg(p,"Test visuel sans consommation de clé.");}
 private Color effectColor(String id){return switch(id){case "rare"->Color.AQUA;case "epic"->Color.PURPLE;case "legendary"->Color.ORANGE;default->Color.SILVER;};}
 private void stageSound(Location c,String id,String stage,Sound nativeSound,float pitch){
 if(!cfg(id).getBoolean("cosmetics.sounds",true))return;
 World w=c.getWorld();w.playSound(c,nativeSound,.85f,pitch);
 if(getConfig().getBoolean("pack.custom-sounds",true))w.playSound(c,"advancedcrates:"+stage,.75f,pitch);
 }
 private void ring(Location c,Color color,double radius,double height,int points,double phase){
 World w=c.getWorld();for(int j=0;j<points;j++){double a=phase+j*2*Math.PI/points;w.spawnParticle(Particle.DUST,c.clone().add(Math.cos(a)*radius,height,Math.sin(a)*radius),1,0,0,0,0,new Particle.DustOptions(color,1.15f));}
 }
 private void worldAnimation(Location loc,String id){
 String k=at(loc);if(!opening.add(k))return;Location c=loc.clone().add(.5,.8,.5);World w=c.getWorld();
 int duration=Math.max(100,Math.min(240,cfg(id).getInt("cosmetics.duration-ticks",140)));
 boolean vfx=cfg(id).getBoolean("cosmetics.enabled",true);
 Color color=effectColor(id);List<ItemDisplay> orbit=new ArrayList<>();List<TextDisplay> captions=new ArrayList<>();List<ItemStack> items=rewards(id);label(k,id,true);
 stageSound(c,id,"open",Sound.BLOCK_CHEST_OPEN,.85f);
 if(loc.getBlock().getState() instanceof org.bukkit.block.Chest chest)chest.open();
 new org.bukkit.scheduler.BukkitRunnable(){
 int t=0;boolean spawned=false;
 private void finish(boolean normal){
 for(Entity d:orbit){d.remove();displays.remove(d.getUniqueId());}
 for(Entity d:captions){d.remove();displays.remove(d.getUniqueId());}
 opening.remove(k);lidAngle(k,0);
 if(w.isChunkLoaded(loc.getBlockX()>>4,loc.getBlockZ()>>4)){if(loc.getBlock().getState() instanceof org.bukkit.block.Chest chest)chest.close();if(valid(id)){label(k,id,false);if(normal){if(vfx)w.spawnParticle(Particle.END_ROD,c,32,.5,.5,.5,.04);stageSound(c,id,"reveal",Sound.BLOCK_NOTE_BLOCK_CHIME,1.4f);}}}cancel();
 }
 public void run(){try{
 if(!valid(id)||!w.isChunkLoaded(loc.getBlockX()>>4,loc.getBlockZ()>>4)||!id.equals(data.getString("locations."+k))){finish(false);return;}
 if(t>=duration){finish(true);return;}
 if(t<=20)lidAngle(k,(float)(Math.PI*.48*Math.sin(Math.PI*.5*t/20)));
 else if(t>=34&&t<=54)lidAngle(k,(float)(Math.PI*.48*Math.max(0,1-(t-34)/20.0)));
 if(t==10)stageSound(c,id,"open",Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.0f);
 if(t>=22&&!spawned){spawned=true;stageSound(c,id,"rise",Sound.BLOCK_NOTE_BLOCK_CHIME,1.1f);
 if(vfx)w.spawnParticle(Particle.END_ROD,c,24,.25,.3,.25,.04);
 for(int i=0;i<Math.min(8,items.size());i++){ItemStack stack=items.get(i).clone();ItemDisplay d=w.spawn(c,ItemDisplay.class,x->{x.setItemStack(stack);x.setPersistent(false);x.setTeleportDuration(2);x.setBillboard(Display.Billboard.CENTER);x.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(),new org.joml.Quaternionf(),new org.joml.Vector3f(.55f,.55f,.55f),new org.joml.Quaternionf()));});orbit.add(d);displays.add(d.getUniqueId());TextDisplay h=w.spawn(c,TextDisplay.class,x->{x.text(Component.text("×"+stack.getAmount()+" ").append(Component.translatable(stack.getType().translationKey())));x.setBillboard(Display.Billboard.CENTER);x.setShadowed(true);x.setPersistent(false);x.setTeleportDuration(2);});captions.add(h);displays.add(h.getUniqueId());}
 }
 if(t==54){lidAngle(k,0);if(loc.getBlock().getState() instanceof org.bukkit.block.Chest chest)chest.close();stageSound(c,id,"close",Sound.BLOCK_CHEST_CLOSE,.9f);}
 if(spawned){double progress=Math.min(1,(t-22)/32.0);double rise=progress*progress*(3-2*progress);
 for(int j=0;j<orbit.size();j++){double a=(t-22)*.026+j*2*Math.PI/orbit.size();double radius=1.15*rise;Location point=c.clone().add(Math.cos(a)*radius,.1+rise*1.35+Math.sin(t*.09+j)*.12,Math.sin(a)*radius);if(orbit.get(j).isValid())orbit.get(j).teleport(point);if(captions.get(j).isValid())captions.get(j).teleport(point.clone().add(0,.35,0));}
 }
 if(vfx){if(t%4==0){ring(c,color,.95,.05,20,t*.04);ring(c,color,.65,.15+Math.min(1.3,t/45.0),12,-t*.07);}
 for(int j=0;j<2;j++){double a=t*.15+j*Math.PI;w.spawnParticle(Particle.END_ROD,c.clone().add(Math.cos(a)*.75,.1+Math.min(1.5,t/40.0),Math.sin(a)*.75),1,0,0,0,0);}}
 t+=2;
 }catch(Exception ex){getLogger().warning("Animation "+id+": "+ex.getMessage());finish(false);}}
 }.runTaskTimer(this,0,2);
 }
 @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] a){try{String sub=a.length==0?"home":a[0].toLowerCase(Locale.ROOT);if(sub.equals("give")&&a.length>=2&&a[1].equalsIgnoreCase("key")){if(a.length!=6){msg(s,"Usage : /ac give key <physical|virtual> <joueur> <coffre> <nombre>");return true;}a=new String[]{"givekey",a[3],a[4],a[5],a[2]};sub="givekey";}boolean admin=Arrays.asList(ADMIN).contains(sub);if(admin&&!s.hasPermission("advancedcrates.admin")){msg(s,"Permission refusée.");return true;}if(!admin&&!s.hasPermission("advancedcrates.use")){msg(s,"Permission refusée.");return true;}if(!healthy&&!Set.of("debug","backup","update","updates").contains(sub)){msg(s,"Stockage indisponible; redémarrage requis.");return true;}Player p=s instanceof Player x?x:null;String id=a.length>1?a[1]:"";switch(sub){
 case "home","list","admin"->{if(p!=null)menu(p,sub,"");else msg(s,String.join(", ",ids()));}
 case "keys"->{if(p!=null)menu(p,"keys","");else msg(s,"Commande en jeu.");}
 case "preview"->{if(p!=null&&valid(id)&&allowed(p,id))menu(p,"preview",id);}
 case "open"->{if(p!=null&&valid(id))open(p,id,a.length>2&&a[2].equalsIgnoreCase("all"));else msg(s,"Usage : /ac open <coffre> [all]");}
 case "daily"->{if(p==null||!valid(id)||!allowed(p,id)||!cfg(id).getBoolean("daily"))break;String path=base(p)+"daily."+id;String today=LocalDate.now(ZoneOffset.UTC).toString();if(today.equals(data.getString(path))){msg(p,"Déjà récupérée aujourd'hui (UTC).");break;}if(keys(p,id)>=1000000)break;data.set(path,today);if(grant(p,id,1))msg(p,"Clé quotidienne enregistrée.");}
 case "rewards"->{if(p!=null)claim(p);}
 case "history"->{if(p!=null)data.getStringList(base(p)+"history").forEach(x->msg(p,x));}
 case "stats"->{if(p!=null)msg(p,"Ouvertures : "+data.getLong(base(p)+"count"));}
 case "pack"->{if(p!=null)sendPack(p);}
 case "create"->{if(!id.matches("[a-z0-9_-]{1,32}")||valid(id)){msg(s,"Identifiant invalide ou existant.");break;}YamlConfiguration y=new YamlConfiguration();y.set("name",id);y.set("animation","instant");y.set("rewards",List.of("BREAD:1"));crates.put(id,y);saveCrate(id);msg(s,"Caisse créée.");}
 case "delete"->{if(valid(id)){Files.deleteIfExists(new File(crateDir,id+".yml").toPath());crates.remove(id);refreshDisplays();msg(s,"Caisse supprimée; anciennes clés conservées.");}}
 case "give","givecrate","givephysical"->{if(sub.equals("givecrate")&&a.length==4&&!valid(id)&&valid(a[2])){String swap=a[1];a[1]=a[2];a[2]=swap;id=a[1];}if(a.length!=4||!valid(id)){msg(s,"Usage : /ac "+sub+" <caisse> <joueur> <quantité>");break;}Player target=Bukkit.getPlayerExact(a[2]);int n=Integer.parseInt(a[3]);if(target==null||n<1||n>576){msg(s,"Joueur absent ou quantité invalide.");break;}boolean ok=sub.equals("give")?grant(target,id,n):giveToken(target,id,sub.equals("givephysical"),n);msg(s,ok?"Distribution réussie.":"Distribution impossible (inventaire plein ou stockage).");if(ok)msg(target,"Tu as reçu "+n+" "+id);}
 case "givekey"->{if(a.length<4||a.length>5){msg(s,"Usage : /ac givekey <joueur> <coffre> <nombre> [virtual|physical]");break;}Player target=Bukkit.getPlayerExact(a[1]);String crate=a[2];if(valid(a[1])&&Bukkit.getPlayerExact(a[2])!=null){crate=a[1];target=Bukkit.getPlayerExact(a[2]);}int n=Integer.parseInt(a[3]);String type=a.length==5?a[4]:"virtual";if(target==null||!valid(crate)||n<1||n>10000||!Set.of("virtual","physical").contains(type)){msg(s,"Joueur, coffre, quantité ou type invalide.");break;}boolean ok=type.equals("virtual")?grant(target,crate,n):giveToken(target,crate,true,n);msg(s,ok?"Clés distribuées : "+n+" "+type:"Distribution impossible.");}
 case "giveall"->{if(a.length<3||!valid(id)){msg(s,"Usage : /ac giveall <coffre> <nombre>");break;}int n=Integer.parseInt(a[2]);if(n<1||n>10000)break;int count=0;for(Player target:Bukkit.getOnlinePlayers())if(grant(target,id,n))count++;msg(s,"Clés distribuées à "+count+" joueurs.");}
 case "setlocation","removelocation"->{if(p==null)break;var block=p.getTargetBlockExact(6);if(block==null)break;if(sub.equals("setlocation")&&!valid(id))break;data.set("locations."+at(block.getLocation()),sub.equals("setlocation")?id:null);if(save()){refreshDisplays();msg(s,"Emplacement enregistré.");}}
 case "addreward"->{if(!valid(id))break;Material m=Material.valueOf(a[2].toUpperCase(Locale.ROOT));int n=Integer.parseInt(a[3]);if(!m.isItem()||m.isAir()||n<1||n>m.getMaxStackSize())throw new IllegalArgumentException("Objet ou quantité invalide.");List<String> r=cfg(id).getStringList("rewards");if(r.size()>=54)throw new IllegalArgumentException("Maximum 54 récompenses.");r.add(m.name()+":"+n);cfg(id).set("rewards",r);saveCrate(id);msg(s,"Récompense ajoutée.");}
 case "clearrewards"->{if(valid(id)){cfg(id).set("rewards",List.of());saveCrate(id);}}
 case "animation"->{if(valid(id)&&Set.of("instant","orbital","cinematic","mystic").contains(a[2])){cfg(id).set("animation",a[2]);saveCrate(id);msg(s,"Animation enregistrée.");}}
 case "reload"->{reloadConfig();loadCrates();refreshDisplays();msg(s,"Configuration rechargée.");}
 case "backup"->{Path dir=getDataFolder().toPath().resolve("backups").resolve(Long.toString(System.currentTimeMillis()));Files.createDirectories(dir);for(String f:List.of("data.yml","config.yml")){Path src=getDataFolder().toPath().resolve(f);if(Files.exists(src))Files.copy(src,dir.resolve(f));}msg(s,"Sauvegarde créée.");}
 case "update","updates"->{if(a.length>1&&a[1].equalsIgnoreCase("pack"))updater.pack(s,a.length>2&&a[2].equalsIgnoreCase("install"));else updater.check(s,a.length>1&&a[1].equalsIgnoreCase("install"));}
 case "effects"->{if(p!=null&&valid(id))testEffects(p,id);else msg(s,"Usage : /ac effects <coffre>");}
 case "debug"->msg(s,"Version "+getPluginMeta().getVersion()+", stockage="+healthy+", caisses="+ids().size());
 default->msg(s,String.join(", ",USER)+(s.hasPermission("advancedcrates.admin")?" | "+String.join(", ",ADMIN):""));
 }}catch(Exception ex){msg(s,"Arguments invalides ou erreur : "+ex.getMessage());}return true;}
 @Override public List<String> onTabComplete(CommandSender s,Command cmd,String alias,String[] a){List<String> opts=new ArrayList<>();if(a.length==1){opts.addAll(Arrays.asList(USER));if(s.hasPermission("advancedcrates.admin"))opts.addAll(Arrays.asList(ADMIN));}else if(a.length==3&&Set.of("update","updates").contains(a[0])&&a[1].equals("pack"))opts.add("install");else if(a.length==3&&a[0].equals("open"))opts.add("all");else if(a.length==2&&a[0].equals("givekey")){for(Player p:Bukkit.getOnlinePlayers())opts.add(p.getName());}else if(a.length==3&&a[0].equals("givekey"))opts.addAll(ids());else if(a.length==5&&a[0].equals("givekey"))opts.addAll(List.of("virtual","physical"));else if(a.length==2&&a[0].equals("give")){opts.add("key");opts.addAll(ids());}else if(a.length==3&&a[0].equals("give")&&a[1].equals("key"))opts.addAll(List.of("virtual","physical"));else if(a.length==4&&a[0].equals("give")&&a[1].equals("key")){for(Player p:Bukkit.getOnlinePlayers())opts.add(p.getName());}else if(a.length==5&&a[0].equals("give")&&a[1].equals("key"))opts.addAll(ids());else if(a.length==6&&a[0].equals("give")&&a[1].equals("key"))opts.addAll(List.of("1","5","10","64"));else if(a.length==2){if(Set.of("update","updates").contains(a[0]))opts.addAll(List.of("install","pack"));else if(Set.of("preview","open","daily","give","givecrate","givephysical","givekey","giveall","delete","setlocation","addreward","clearrewards","animation","effects").contains(a[0]))opts.addAll(ids());}else if(a.length==3&&Set.of("givekey","give","givecrate","givephysical").contains(a[0]))for(Player p:Bukkit.getOnlinePlayers())opts.add(p.getName());else if(a.length==3&&a[0].equals("animation"))opts.addAll(List.of("instant","orbital","cinematic","mystic"));else if(a.length==3&&a[0].equals("addreward"))for(Material m:Material.values()){if(m.isItem()&&!m.isAir())opts.add(m.name());}else if(a.length==4&&Set.of("givekey","give","givecrate","givephysical","addreward").contains(a[0])||a.length==3&&a[0].equals("giveall"))opts.addAll(List.of("1","5","10","16","32","64"));String prefix=a[a.length-1].toLowerCase(Locale.ROOT);return opts.stream().filter(x->x.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();}
}
