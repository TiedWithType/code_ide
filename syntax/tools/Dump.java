import java.nio.file.*;import java.util.*;import javax.xml.parsers.*;import org.w3c.dom.*;import javax.swing.text.Segment;import org.gjt.sp.jedit.Mode;import org.gjt.sp.jedit.syntax.*;
/** Dump <syntaxDir> <mode> <file>: tokeny jEdit linia po linii jako [TYP|tekst]. */
public class Dump {
 public static void main(String[] a) throws Exception {
  Path base=Path.of(a[0]).toAbsolutePath();
  ModeProvider.instance=new ModeProvider(){@Override public void loadMode(Mode m){super.loadMode(m,new XModeHandler(m.getName()){
   protected void error(String id,Object arg){System.err.println("LOAD_ERROR "+m.getName()+" "+id+" "+arg);}
   protected TokenMarker getTokenMarker(String n){var t=getMode(n);return t==null?null:t.getTokenMarker();}});}};
  var f=DocumentBuilderFactory.newInstance();f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
  var modes=f.newDocumentBuilder().parse(base.resolve("modes/catalog").toFile()).getElementsByTagName("MODE");
  for(int i=0;i<modes.getLength();i++){var e=(Element)modes.item(i);var m=new Mode(e.getAttribute("NAME").toLowerCase(Locale.ROOT));m.setProperty("file",base.resolve("modes").resolve(e.getAttribute("FILE")).toString());m.init();ModeProvider.instance.addMode(m);}
  var mode=ModeProvider.instance.getMode(a[1].toLowerCase(Locale.ROOT));mode.loadIfNecessary();var tm=mode.getTokenMarker();
  TokenMarker.LineContext ctx=null;int n=0;
  for(String line:Files.readAllLines(Path.of(a[2]))){n++;var h=new DefaultTokenHandler();h.init();ctx=tm.markTokens(ctx,h,new Segment(line.toCharArray(),0,line.length()));
   var sb=new StringBuilder(String.format("%3d ",n));
   byte prev=-1;StringBuilder run=new StringBuilder();
   for(Token t=h.getTokens();;t=t.next){boolean end=t==null||t.id==Token.END;
    if(end||t.id!=prev){if(run.length()>0)sb.append(prev==Token.NULL?run:"["+Token.tokenToString(prev)+"|"+run+"]");run.setLength(0);if(end)break;prev=t.id;}
    run.append(line,t.offset,t.offset+t.length);}
   System.out.println(sb);}
 }
}
