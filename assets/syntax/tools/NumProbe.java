import java.nio.file.*;import java.util.*;import javax.xml.parsers.*;import org.w3c.dom.*;import javax.swing.text.Segment;import org.gjt.sp.jedit.Mode;import org.gjt.sp.jedit.syntax.*;
/** NumProbe dir "mode1,mode2" "lit1 lit2 ...": czy każdy literał jest w całości DIGIT. */
public class NumProbe {
 public static void main(String[] a)throws Exception{
  Path base=Path.of(a[0]).toAbsolutePath();
  ModeProvider.instance=new ModeProvider(){@Override public void loadMode(Mode m){super.loadMode(m,new XModeHandler(m.getName()){protected void error(String id,Object arg){}protected TokenMarker getTokenMarker(String n){var t=getMode(n);return t==null?null:t.getTokenMarker();}});}};
  var f=DocumentBuilderFactory.newInstance();f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
  var ms=f.newDocumentBuilder().parse(base.resolve("modes/catalog").toFile()).getElementsByTagName("MODE");
  for(int i=0;i<ms.getLength();i++){var e=(Element)ms.item(i);var m=new Mode(e.getAttribute("NAME").toLowerCase(Locale.ROOT));m.setProperty("file",base.resolve("modes").resolve(e.getAttribute("FILE")).toString());m.init();ModeProvider.instance.addMode(m);}
  for(String mn:a[1].split(",")){var m=ModeProvider.instance.getMode(mn);m.loadIfNecessary();var tm=m.getTokenMarker();var bad=new ArrayList<String>();
   for(String lit:a[2].split(" ")){String line="x = "+lit+" ;";var h=new DefaultTokenHandler();h.init();tm.markTokens(null,h,new Segment(line.toCharArray(),0,line.length()));
    boolean ok=false;for(Token t=h.getTokens();t!=null;t=t.next)if(t.id==Token.DIGIT&&t.offset==4&&t.length==lit.length())ok=true;
    if(!ok)bad.add(lit);}
   System.out.println(String.format("%-12s %s",mn,bad.isEmpty()?"OK":"źle: "+bad));}
 }
}
