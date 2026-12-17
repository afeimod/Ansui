import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import javax.imageio.ImageIO;
public class PreviewSkins {
 static File skins=new File("app/src/main/assets/controller-skin");
 static BufferedImage get(String name)throws Exception{return ImageIO.read(new File(skins,name+".png"));}
 static void at(Graphics2D g,String name,int x,int y,float scale)throws Exception{BufferedImage b=get(name);int w=Math.round(b.getWidth()*scale),h=Math.round(b.getHeight()*scale);g.drawImage(b,x-w/2,y-h/2,w,h,null);}
 public static void main(String[]a)throws Exception{
  BufferedImage base=ImageIO.read(new File("app/src/main/assets/shell-no-buttons.png"));
  BufferedImage preview=new BufferedImage(1858,838,BufferedImage.TYPE_INT_ARGB);Graphics2D g=preview.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);g.drawImage(base,0,0,1858,838,null);
  int[][]p={{143,216},{1714,442},{79,442},{143,382},{208,442},{143,503},{1779,216},{1714,277},{1714,156},{1649,216},{114,32},{188,596},{225,92},{1632,92},{1744,32},{1669,596},{110,700},{1748,700}};
  String[]n={"stick-left","stick-right","left","up","right","down","a","b","x","y","l","capture","minus","plus","r","home","l2","r2"};
  for(int i=0;i<n.length;i++)at(g,n[i],p[i][0],p[i][1],i==10||i==14?.45f:i>=16?.525f:1f);
  g.dispose();ImageIO.write(preview,"PNG",new File("build/skin-default-preview.png"));
  BufferedImage sheet=new BufferedImage(840,400,BufferedImage.TYPE_INT_ARGB);g=sheet.createGraphics();g.setColor(new Color(42,49,59));g.fillRect(0,0,840,400);g.setColor(Color.WHITE);g.setFont(new Font("SansSerif",Font.PLAIN,15));
  int i=0;for(String name:n){int x=70+i%6*140,y=85+i/6*130;BufferedImage b=get(name);float f=Math.min(100f/b.getWidth(),80f/b.getHeight());at(g,name,x,y,f);g.drawString(name,x-50,y+55);i++;}g.dispose();ImageIO.write(sheet,"PNG",new File("build/skin-sheet-preview.png"));
 }
}