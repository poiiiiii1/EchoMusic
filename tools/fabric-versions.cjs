'use strict';
// Generate platform bindings from the same 1.21.1 client. Each variant is compiled against
// the target release's own game and Fabric API. Only the mod's code goes in the output.
const fs=require('node:fs'),path=require('node:path'),{spawn}=require('node:child_process');
const root=path.resolve(__dirname,'..'),matrix=path.join(root,'build/matrix');
const mc=process.env.MC_HOME||path.join(process.env.USERPROFILE,'Desktop/mc/.minecraft');
const assets=path.join(root,'fabric/resources');
const version=JSON.parse(fs.readFileSync(assets+'/fabric.mod.json','utf8')).version;
const release=path.join(root,'dist/Fabric-'+version);
const src=path.join(root,'fabric/src/cn/echo/fabric');
const files=fs.readdirSync(src).filter(f=>f.endsWith('.java'));
const libDir=path.join(mc,'libraries');
const jars=fs.readdirSync(libDir,{recursive:true}).filter(f=>/^(fabric-loader-0\.20\.1|lwjgl(-glfw)?-3\.3\.3|gson-2\.10\.1|netty-(buffer|common|transport|codec)-4\.1\.97.Final|guava-32.*|datafixerupper-8.*|brigadier-1\.3.*|authlib-6.*|joml-1\.10\.5|slf4j-api-2.*|fastutil-8.*|jsr305-3.*)\.jar$/.test(path.basename(f))).map(f=>path.join(libDir,f));
const remap=path.join(root,'build/fabric/remapper.jar');
const work=path.join(root,'build/fabric');
const requested=process.argv.slice(2);
const versions=requested.length?requested:fs.readdirSync(matrix).filter(v=>fs.existsSync(path.join(matrix,v,'target.json')));
function command(cwd,bin,args){
 return new Promise((resolve,reject)=>{
  const p=spawn(bin,args,{cwd,windowsHide:true});let data='';
  p.stdout.on('data',b=>data+=b);p.stderr.on('data',b=>data+=b);
  p.on('error',reject);p.on('exit',c=>c?reject(Error(data)):resolve(data));
 });
}
function inputEvents(code,moj){
 const click=moj?'net.minecraft.client.input.MouseButtonEvent':'net.minecraft.client.gui.Click';
 const key=moj?'net.minecraft.client.input.KeyEvent':'net.minecraft.client.input.KeyInput';
 const ch=moj?'net.minecraft.client.input.CharacterEvent':'net.minecraft.client.input.CharInput';
 return code
  .replace('mouseClicked(double a,double b,int button){','mouseClicked('+click+' e,boolean twice){double a=e.x(),b=e.y();int button=e.button();')
  .replace('mouseReleased(double a,double b,int button){','mouseReleased('+click+' e){')
  .replace('mouseDragged(double a,double b,int button,double dx,double dy){','mouseDragged('+click+' e,double dx,double dy){double a=e.x(),b=e.y();')
  .replace('charTyped(char ch,int mods){','charTyped('+ch+' e){int ch=e.codepoint();')
  .replace('input(String.valueOf(ch))','input(new String(Character.toChars(ch)))')
  .replace('keyPressed(int key,int scancode,int mods){','keyPressed('+key+' e){int key=e.key(),mods=e.modifiers();')
  .replace('isPaste(key)','e.isPaste()').replace('super.keyPressed(key,scancode,mods)','super.keyPressed(e)');
}
function legacyNetwork(s){
 return s.replace('import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;','import net.minecraft.network.PacketByteBuf;\nimport net.minecraft.util.Identifier;\nimport io.netty.buffer.Unpooled;')
  .replace('private PlayerModel model;','private static final Identifier CHANNEL=new Identifier("echo","music");\n    private PlayerModel model;')
  .replace(/        PayloadTypeRegistry\.playC2S[\s\S]*?receive\(packet.bytes\(\)\)\);/,'        ClientPlayNetworking.registerGlobalReceiver(CHANNEL,(mc,handler,buf,sender)->{\n            int n=buf.readableBytes();if(n>24001)return;byte[] bytes=new byte[n];buf.readBytes(bytes);mc.execute(()->receive(bytes));\n        });')
  .replace('ClientPlayNetworking.canSend(Wire.TYPE)','ClientPlayNetworking.canSend(CHANNEL)')
  .replace('ClientPlayNetworking.send(new Wire(d.toString().getBytes(StandardCharsets.UTF_8)));','ClientPlayNetworking.send(CHANNEL,new PacketByteBuf(Unpooled.wrappedBuffer(d.toString().getBytes(StandardCharsets.UTF_8))));');
}
function named(s,k){
 if(k<170)s=s.replace('mc.player.getYaw()', 'mc.player.yaw');
 if(k<205)s=legacyNetwork(s);
 if(k>=202&&k<205)s=s.replace('import net.fabricmc.fabric.api.client.networking.v1.*;', 'import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;\nimport net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;');
 if(k<210)s=s.replaceAll('Identifier.of(','new Identifier(');
 if(k<190)s=s.replaceAll('Text.literal(', 'new net.minecraft.text.LiteralText(');
 if(k<202)s=s.replace('mouseScrolled(double a,double b,double dx,double dy)','mouseScrolled(double a,double b,double dy)');
 if(k<200){
  s=s.replaceAll('net.minecraft.client.gui.DrawContext','net.minecraft.client.util.math.MatrixStack').replaceAll('DrawContext','MatrixStack');
  s=s.replaceAll('ctx.fill(', 'net.minecraft.client.gui.DrawableHelper.fill(ctx,');
  s=s.replace('ctx.drawTexture(id,left,top,w,h,u,0f,pixels,th,tw,th);',(k<170?'MinecraftClient.getInstance().getTextureManager().bindTexture(id);':'RenderSystem.setShaderTexture(0,id);')+'\n        net.minecraft.client.gui.DrawableHelper.drawTexture(ctx,left,top,w,h,u,0f,pixels,th,tw,th);');
 }
 if(k<170)s=s.replaceAll('RenderSystem.setShaderColor(', 'RenderSystem.color4f(');
 if(k<=170)s=s.replace('mc.setScreen(','mc.openScreen(').replace('data.setColor(','data.setPixelColor(');
 if(k<=180)s=s.replace('shouldPause()','isPauseScreen()');
 if(k<182)s=s.replaceAll('close()','onClose()');
 if(k>=212)s=s.replace('RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();','').replace('RenderSystem.disableBlend();','').replace('ctx.drawTexture(id,left,top,w,h,u,0f,','ctx.drawTexture('+(k>=216?'net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED':'net.minecraft.client.render.RenderLayer::getGuiTextured')+',id,left,top,u,0f,w,h,')
  .replace('data.setColor(x,y,(v&0xff00ff00)|((v&255)<<16)|((v>>>16)&255));','data.setColorArgb(x,y,v);');
 if(k>=212)s=s.replace('RenderSystem.setShaderColor(1,1,1,a);','int tint=(Math.round(255*a)<<24)|0xffffff;')
  .replace('RenderSystem.setShaderColor(1,1,1,1);','').replace('w,h,pixels,th,tw,th);','w,h,pixels,th,tw,th,tint);');
 if(k>=215)s=s.replace('new NativeImageBackedTexture(tw,th,false)','new NativeImageBackedTexture("EchoMusic",tw,th,false)').replace('texture.setFilter(true,false);','');
 if(k>=219)s=inputEvents(s,false).replace('String category="category.echomusic"', 'KeyBinding.Category category=KeyBinding.Category.create(net.minecraft.util.Identifier.of("echomusic","music"))');
 return s;
}
function modern(s,k){
 s=inputEvents(s,true)
  .replace("mc.player.getYaw()", "mc.player.getYRot()")
  .replaceAll('net.minecraft.network.RegistryByteBuf','net.minecraft.network.RegistryFriendlyByteBuf')
  .replaceAll('RegistryByteBuf','RegistryFriendlyByteBuf')
  .replaceAll('net.minecraft.network.codec.PacketCodec','net.minecraft.network.codec.StreamCodec')
  .replaceAll('PacketCodec','StreamCodec').replace('StreamCodec.of(','StreamCodec.ofMember(')
  .replace('net.minecraft.network.packet.CustomPayload','net.minecraft.network.protocol.common.custom.CustomPacketPayload')
  .replaceAll('CustomPayload','CustomPacketPayload').replaceAll('Id<','Type<').replace('getId()','type()')
  .replaceAll('net.minecraft.util.Identifier','net.minecraft.resources.Identifier').replaceAll('Identifier.of(','Identifier.fromNamespaceAndPath(')
  .replaceAll('net.minecraft.client.util.Window','com.mojang.blaze3d.platform.Window')
  .replaceAll('net.minecraft.client.gui.DrawContext','net.minecraft.client.gui.GuiGraphicsExtractor').replaceAll('DrawContext','GuiGraphicsExtractor')
  .replaceAll('net.minecraft.client.gui.screen.Screen','net.minecraft.client.gui.screens.Screen')
  .replaceAll('net.minecraft.text.Text','net.minecraft.network.chat.Component').replaceAll('Text.literal(','Component.literal(')
  .replace('net.minecraft.client.option.KeyBinding','net.minecraft.client.KeyMapping')
  .replaceAll('KeyBinding','KeyMapping').replaceAll('keybinding','keymapping')
  .replace('String category="category.echomusic"','KeyMapping.Category category=KeyMapping.Category.register(net.minecraft.resources.Identifier.fromNamespaceAndPath("echomusic","music"))')
  .replaceAll('.wasPressed()','.consumeClick()')
  .replaceAll('MinecraftClient','Minecraft')
  .replaceAll('getNetworkHandler()', 'getConnection()')
  .replace('getUuid()', 'getUUID()')
  .replaceAll('getScaleFactor()', 'getGuiScale()').replace('getScaledWidth()', 'getGuiScaledWidth()').replace('getScaledHeight()', 'getGuiScaledHeight()')
  .replaceAll('mc.currentScreen',k>=262?'mc.gui.screen()':'mc.screen').replace('mc.setScreen(',k>=262?'mc.gui.setScreen(':'mc.setScreen(')
  .replace('mc.options.hudHidden',k>=262?'mc.gui.hud.isHidden()':'mc.options.hideGui')
  .replace('mc.player.sendMessage(', 'mc.player.sendOverlayMessage(').replace('EchoMusic"),true);','EchoMusic"));')
  .replace('(ctx,tick)->drawHud(ctx)',k>=264?'ctx->drawHud(ctx)':'(ctx,tick)->drawHud(ctx)')
  .replace('net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback','net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry')
  .replace('HudRenderCallback.EVENT.register(', 'HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("echomusic","lyrics"),')
  .replace('playC2S()', 'serverboundPlay()').replace('playS2C()', 'clientboundPlay()')
  .replaceAll('client.getWindow()','minecraft.getWindow()').replace('client.keyboard.getClipboard()', 'minecraft.keyboardHandler.getClipboard()')
  .replace('shouldPause()', 'isPauseScreen()').replaceAll('close()','onClose()')
  .replace('void render(GuiGraphicsExtractor ctx,int mx,int my,float dt){',k>=264?'void extractRenderState(GuiGraphicsExtractor ctx){int mx=ctx.mouseX(),my=ctx.mouseY();':'void extractRenderState(GuiGraphicsExtractor ctx,int mx,int my,float dt){')
  .replace('import net.minecraft.client.texture.*;','import net.minecraft.client.renderer.texture.*;\nimport com.mojang.blaze3d.platform.NativeImage;')
  .replaceAll('NativeImageBackedTexture','DynamicTexture').replace('new DynamicTexture(tw,th,false)','new DynamicTexture("EchoMusic",tw,th,false)')
  .replace('registerTexture(id,texture)','register(id,texture)').replace('destroyTexture(id)','release(id)').replace('texture.getImage()','texture.getPixels()')
  .replace('data.setColor(','data.setPixelABGR(').replace('texture.setFilter(true,false);','')
  .replace('RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();','').replace('RenderSystem.disableBlend();','')
  .replace('RenderSystem.setShaderColor(1,1,1,a);', 'int tint=(Math.round(255*a)<<24)|0xffffff;')
  .replace('RenderSystem.setShaderColor(1,1,1,1);','')
  .replace('ctx.drawTexture(id,left,top,w,h,u,0f,pixels,th,tw,th);','ctx.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,id,left,top,u,0f,w,h,pixels,th,tw,th,tint);');
 if(k>=264)s=s.replace('private DynamicTexture texture;', 'private NativeImage texture;\n    private com.mojang.renderpearl.api.textures.GpuTexture gpu;\n    private com.mojang.renderpearl.api.textures.GpuTextureView view;')
  .replace('texture=new DynamicTexture("EchoMusic",tw,th,false);','texture=new NativeImage(tw,th,false);')
  .replace('mc.getTextureManager().register(id,texture);','gpu=RenderSystem.getDevice().createTexture("EchoMusic",com.mojang.renderpearl.api.textures.GpuTexture.USAGE_COPY_DST|com.mojang.renderpearl.api.textures.GpuTexture.USAGE_TEXTURE_BINDING,com.mojang.renderpearl.api.GpuFormat.RGBA8_UNORM,tw,th,1,1);\n            view=RenderSystem.getDevice().createTextureView(gpu);\n            mc.getTextureManager().registerProvider(id,new ExternalTextureProvider(new TextureResources(gpu,view,RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.LINEAR))));')
  .replace('texture.getPixels()', 'texture').replace('texture.upload();','texture.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(),gpu);')
  .replace('net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED','net.minecraft.client.gui.GuiPipeline.TEXTURED')
  .replace('Minecraft.getInstance().getTextureManager().release(id);','{Minecraft.getInstance().getTextureManager().release(id);view.close();gpu.close();texture.close();}');
 return s;
}
async function build(v){
 const dir=path.join(matrix,v);
 const meta=require(dir+'/target.json'),[major,minor,patch=0]=v.split('.').map(Number);
 const modernGame=major>=26,k=modernGame?260+minor:minor*10+patch;
 const jvm=meta.java;
 const cp=[...(modernGame?['client.jar','modules.jar']:['named.jar','api.jar']),work+'/jlayer.jar',work+'/flac.jar',work+'/aac.jar',matrix+'/annotations.jar',...jars].join(path.delimiter);
 const sources=[];
 for(const sub of ['generated','classes','resources'])fs.mkdirSync(dir+'/'+sub,{recursive:true});
 for(const cls of fs.readdirSync(dir+'/classes',{recursive:true}).filter(s=>s.endsWith('.class')))fs.unlinkSync(path.join(dir,'classes',cls));
 for(const name of files){
  if(k===219&&name==='WorldLyrics.java')continue;
  if(name==='Wire.java'&&k<205)continue;
  let raw=fs.readFileSync(k!==211&&name==='WorldLyrics.java'?path.join(root,'tools','WorldLyricsCompat.java.template'):src+'/'+name,'utf8').replace(/\r\n/g,'\n');
  if(k!==211){
    if(name==='EchoClient.java')raw=raw.replace('private final WorldLyrics scene=new WorldLyrics();','').replace('scene.release();','').replace('scene.draw(c,model,art)','WorldLyrics.draw(c,model)');
    if(name==='Surface.java')raw=raw.replace(/if\(full\)\{texture.upload[\s\S]*?\n            \}/,'texture.upload();texture.setFilter(true,false);');
    if(name==='Deck.java')raw=raw.replace(',s.world==4?"locate":"pin"','');
    if(name==='Settings.java')raw=raw.replace('world,0,4','world,0,3');
  }
  let out=name.match(/^(PlayerScreen|EchoClient|Surface|Wire)\./)?(modernGame?modern(raw,k):named(raw,k)):raw;
  if(name==='EchoClient.java'&&k===219)out=out.replace(/^.*WorldRenderEvents.*$/m,'');
  if(name==='EchoClient.java'&&k>=220)out=out.replace('v1.WorldRenderEvents.AFTER_ENTITIES',modernGame?'v1.level.LevelRenderEvents.COLLECT_SUBMITS':'v1.world.WorldRenderEvents.AFTER_ENTITIES');
  if(name==='WorldLyrics.java'){
    if(k<194)out=out.replace('TextRenderer.TextLayerType.NORMAL','false');
    if(k<193)out=out.replaceAll('RotationAxis','Vec3f').replaceAll('rotationDegrees','getDegreesQuaternion');
    if(k<180)out=out.replace('getPositionMatrix()', 'getModel()');
    if(k>=220)out=out.replaceAll('c.camera()', 'mc.gameRenderer.getCamera()').replace('getPos()', 'getCameraPos()');
    if(k>=220&&!modernGame)out=out.replace('v1.WorldRenderContext','v1.world.WorldRenderContext').replace('c.matrixStack()','c.matrices()');
    if(modernGame)out=out.replace('v1.WorldRenderContext','v1.level.'+(k>=264?'LevelSubmitContext':'LevelRenderContext'))
      .replace('draw(WorldRenderContext','draw('+(k>=264?'LevelSubmitContext':'LevelRenderContext'))
      .replaceAll('MinecraftClient','Minecraft').replace('mc.options.hudHidden',k>=262?'mc.gui.hud.isHidden()':'mc.options.hideGui')
      .replace('net.minecraft.client.font.TextRenderer','net.minecraft.client.gui.Font')
      .replace('net.minecraft.client.util.math.MatrixStack','com.mojang.blaze3d.vertex.PoseStack')
      .replace('net.minecraft.util.math.RotationAxis','com.mojang.math.Axis')
      .replace('||c.consumers()==null','').replace('MatrixStack pose=c.matrixStack()', 'PoseStack pose=c.poseStack()')
      .replace('pose.push()','pose.pushPose()').replace('pose.pop()', 'pose.popPose()')
      .replaceAll('pose.multiply(RotationAxis.POSITIVE_', 'pose.mulPose(Axis.').replaceAll('.rotationDegrees(', 'P.rotationDegrees(')
      .replace('mc.gameRenderer.getCamera().getYaw()', 'mc.player.getYRot()')
      .replace('mc.player.getY()-mc.gameRenderer.getCamera().getCameraPos().y','-mc.player.getEyeHeight()')
      .replace('mc.textRenderer.getWidth(line)','mc.font.width(line)')
      .replace(/mc\.textRenderer\.draw.*;/,'c.submitNodeCollector().order(0).submitText(pose,-w*.5f,0,net.minecraft.network.chat.Component.literal(line).getVisualOrderText(),true,Font.DisplayMode.NORMAL,15728880,0xffedfffa,0,0);');
  }
  if(name==='EchoClient.java'&&modernGame)out=out.replace('getHandle()','handle()').replace('getMainHandStack()', 'getMainHandItem()').replaceAll('net.minecraft.item.', 'net.minecraft.world.item.').replaceAll('currentScreenHandler','containerMenu').replaceAll('net.minecraft.screen.GenericContainerScreenHandler','net.minecraft.world.inventory.ChestMenu').replace('chest.getRows()', 'chest.getRowCount()').replace('getStack()','getItem()').replace('model.t("disconnected")),true);','model.t("disconnected")));');
  if(name==='WorldLyrics.java'&&k>=263)out=out.replaceAll('pose.mulPose(','pose.rotate(');
  if(name==='Deck.java'&&k===219)out=out.replace(/        choice\("world".*/, '        text(t("unavailable"),640,248,344,14,sub);');
  if(name==='PlayerScreen.java'&&modernGame)out=out.replace('getHandle()', 'handle()');
  const f='generated/'+name;fs.writeFileSync(dir+'/'+f,out);sources.push(f);
 }
 let descriptor=JSON.parse(fs.readFileSync(assets+'/fabric.mod.json','utf8'));
 descriptor.depends.minecraft=v;descriptor.depends.java='>='+jvm;
 if(k<192){delete descriptor.depends['fabric-api'];descriptor.depends.fabric='*'}
 fs.writeFileSync(dir+'/resources/fabric.mod.json',JSON.stringify(descriptor,null,2));
 await command(dir,'javac',['-J-XX:ActiveProcessorCount=3','-J-Xmx420m','-J-Duser.language=en','--release',String(jvm),'-proc:none','-encoding','UTF-8','-cp',cp,'-d','classes',...sources]);
 const dest=release+'/EchoMusic-Fabric-'+v+'-'+descriptor.version+'.jar';
 if(!modernGame){
  if(fs.existsSync(dir+'/prod.jar'))fs.unlinkSync(dir+'/prod.jar');
  await command(dir,'java',['-XX:ActiveProcessorCount=3','-Xmx420m','-cp',remap,'net.fabricmc.tinyremapper.Main','classes','prod.jar','map.tiny','named','intermediary','named.jar','api.jar','--ignoreConflicts']);
  fs.copyFileSync(dir+'/prod.jar',dest);
 }else await command(dir,'jar',['cfM',dest,'-C','classes','.']);
 await command(dir,'jar',['uf',dest,'-C','resources','.','-C',assets,'echo','-C',work+'/audio','javazoom','-C',work+'/audio','org/jflac','-C',work+'/audio','net/sourceforge/jaad',...['Apache-2.0.txt','assets','LGPL-2.0.txt','THIRD-PARTY.txt'].flatMap(p=>['-C',assets,p])]);
 return meta;
}
fs.mkdirSync(release,{recursive:true});
const todo=[...versions];
let failed=0;
async function worker(){
 while(todo.length){
  const v=todo.shift();
  try{const meta=await build(v);fs.writeFileSync(matrix+'/'+v+'/result.txt','PASS');console.log(v,'PASS',meta.api)}
  catch(e){failed++;console.log(v,'FAIL',e.message.split('\n')[0]);fs.writeFileSync(matrix+'/'+v+'/result.txt',e.message)}
 }
}
Promise.all([worker(),worker(),worker()]).then(()=>{if(failed)process.exitCode=1});
