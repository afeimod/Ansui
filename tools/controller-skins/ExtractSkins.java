import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import javax.imageio.ImageIO;
public class ExtractSkins {
 static File out=new File("app/src/main/assets/controller-skin");
 static BufferedImage original;
 static void extract(String name,int x,int y,int half,Shape mask)throws Exception{
  int n=half*2;BufferedImage img=new BufferedImage(n,n,BufferedImage.TYPE_INT_ARGB);
  for(int iy=0;iy<n;iy++)for(int ix=0;ix<n;ix++){
   int count=0;for(int sy=0;sy<4;sy++)for(int sx=0;sx<4;sx++)if(mask.contains(ix+(sx+.5)/4,iy+(sy+.5)/4))count++;
   int rgb=original.getRGB(x-half+ix,y-half+iy);
   int red=(rgb>>>16)&255,green=(rgb>>>8)&255,blue=rgb&255;
   int low=Math.min(red,Math.min(green,blue)),high=Math.max(red,Math.max(green,blue));
   if(high-low>12)rgb=(low<<16)|(low<<8)|low;
   img.setRGB(ix,iy,(count*255/16)<<24|(rgb&0xffffff));
  }
  ImageIO.write(img,"PNG",new File(out,name+".png"));
 }
 static Shape round(int h,int r){return new Ellipse2D.Float(h-r,h-r,2*r,2*r);}
 static void shoulder(String name)throws Exception{
  int w=160,h=88;BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);Graphics2D g=img.createGraphics();
  g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
  g.setColor(new Color(0,0,0,90));g.fillRoundRect(5,11,150,73,29,29);
  g.setPaint(new GradientPaint(0,5,new Color(76,80,85),0,77,new Color(12,14,17)));g.fillRoundRect(5,4,150,73,29,29);
  g.setStroke(new BasicStroke(2));g.setColor(new Color(112,117,123));g.drawRoundRect(6,5,148,70,28,28);
  g.setPaint(new GradientPaint(0,13,new Color(65,69,73),0,66,new Color(31,34,38)));g.fillRoundRect(13,12,134,52,23,23);
  g.setFont(new Font("SansSerif",Font.BOLD,32));FontMetrics fm=g.getFontMetrics();g.setColor(new Color(236,239,243));g.drawString(name,(w-fm.stringWidth(name))/2,50);g.dispose();ImageIO.write(img,"PNG",new File(out,name.toLowerCase()+".png"));
 }
 public static void main(String[]args)throws Exception{
  original=ImageIO.read(new File("build/original-shell.png"));out.mkdirs();
  int[][] pts={{143,216},{1714,442},{79,442},{143,382},{208,442},{143,503},{1779,216},{1714,277},{1714,156},{1649,216}};
  String[]names={"stick-left","stick-right","left","up","right","down","a","b","x","y"};
  for(int i=0;i<10;i++)extract(names[i],pts[i][0],pts[i][1],i<2?72:36,round(i<2?72:36,i<2?66:31));
  for(int i=0;i<2;i++){
   int x=pts[i][0],y=pts[i][1];extract("cap-"+(i==0?"left":"right"),x,y,52,round(52,48));
   Area ring=new Area(round(72,66));ring.subtract(new Area(round(72,47)));extract("ring-"+(i==0?"left":"right"),x,y,72,ring);
  }
  extract("capture",188,596,32,new RoundRectangle2D.Float(6,6,52,52,10,10));
  extract("home",1669,596,40,round(40,34));
  extract("minus",225,92,30,new RoundRectangle2D.Float(7,22,46,16,4,4));
  Area plus=new Area(new RoundRectangle2D.Float(7,23,46,14,3,3));plus.add(new Area(new RoundRectangle2D.Float(23,7,14,46,3,3)));extract("plus",1632,92,30,plus);
  for(String s:new String[]{"L","R","L2","R2"})shoulder(s);
 }
}
