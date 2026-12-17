import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/** Run with the JDK, without Android: prevents blank/opaque controller skin regressions. */
public class ControllerSkinAssetsTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        Path assets=Path.of("app/src/main/assets");
        byte[] base=Files.readAllBytes(assets.resolve("shell-no-buttons.png"));
        check(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(base)).equals(
            "12728cd8688e06119a95c7c9ca74574819743829a075fe04ec5fc7589ae10ac9"),"User-provided shell must be preserved exactly");
        String[] names={"stick-left","stick-right","ring-left","ring-right","cap-left","cap-right","left","up","right","down","a","b","x","y","l","r","l2","r2","plus","minus","capture","home"};
        for(String name:names){
            BufferedImage img=ImageIO.read(assets.resolve("controller-skin/"+name+".png").toFile());
            check(img!=null&&img.getWidth()>20&&img.getHeight()>20,"Missing PNG: "+name);
            check(img.getColorModel().hasAlpha(),"Skin needs transparency: "+name);
            int opaque=0,transparent=0,partial=0;
            for(int y=0;y<img.getHeight();y++)for(int x=0;x<img.getWidth();x++){
                int alpha=img.getRGB(x,y)>>>24;
                if(alpha==0)transparent++;else if(alpha==255)opaque++;else partial++;
            }
            check(opaque>100&&transparent>100&&partial>0,"Empty/opaque/un-antialiased skin: "+name);
            if(name.startsWith("ring"))check((img.getRGB(img.getWidth()/2,img.getHeight()/2)>>>24)==0,"Stick socket must not retain its old fixed cap");
            if(name.startsWith("cap"))check((img.getRGB(img.getWidth()/2,img.getHeight()/2)>>>24)==255,"Stick cap center is missing");
        }
        System.out.println("PASS: exact user base image and 22 separate antialiased transparent PNG skins");
    }
}
