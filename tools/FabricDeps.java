import java.io.*;
import java.util.*;
import java.util.zip.*;

public class FabricDeps {
    static Set<String> seen=new HashSet<>();
    static void api(ZipInputStream src,ZipOutputStream dest)throws Exception{
        for(ZipEntry e;(e=src.getNextEntry())!=null;){
            String name=e.getName();
            if(name.startsWith("META-INF/jars/")&&name.matches(".*/fabric-(api-base|key-binding-api-v1|key-mapping-api-v1|lifecycle-events-v1|networking-api-v1|rendering-v1|events-lifecycle-v0|networking-v0)-.*\\.jar")){
                api(new ZipInputStream(new ByteArrayInputStream(src.readAllBytes())),dest);
            }else if(name.startsWith("net/fabricmc/fabric/")&&name.endsWith(".class")&&seen.add(name)){
                dest.putNextEntry(new ZipEntry(name));src.transferTo(dest);dest.closeEntry();
            }
        }
    }
    public static void main(String[] args)throws Exception{
        try(var dst=new ZipOutputStream(new FileOutputStream("modules.jar"));var src=new ZipInputStream(new FileInputStream("fapi.jar"))){
            api(src,dst);
            for(String arg:args)try(var mod=new ZipInputStream(new FileInputStream(arg))){api(mod,dst);}
        }
        if(seen.size()<20)throw new IOException("API modules missing");
        if(new File("yarn.jar").isFile())try(var z=new ZipFile("yarn.jar");var out=new FileOutputStream("map.tiny")){
            z.getInputStream(z.getEntry("mappings/mappings.tiny")).transferTo(out);
        }
    }
}
