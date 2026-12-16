import java.nio.file.*;import java.util.*;import javax.xml.parsers.*;import org.w3c.dom.*;import javax.swing.text.Segment;import org.gjt.sp.jedit.Mode;import org.gjt.sp.jedit.syntax.*;
/** Dla każdego trybu z lineComment / commentStart+commentEnd: czy tekst po znaczniku jest komentarzem. */
public class CommentProbe {
 static byte[] types(TokenMarker tm,String line){byte[] t=new byte[line.length()];var h=new DefaultTokenHandler();h.init();tm.markTokens(null,h,new Segment(line.toCharArray(),0,line.length()));for(Token k=h.getTokens();k!=null;k=k.next)if(k.id!=Token.END)Arrays.fill(t,k.offset,k.offset+k.length,k.id);return t;}
 static boolean comment(byte b){String s=Token.tokenToString(b);return s.startsWith("COMMENT");}
 public static void main(String[] a)throws Exception{
  Path base=Path.of(a[0]).toAbsolutePath();
  ModeProvider.instance=new ModeProvider(){@Override public void loadMode(Mode m){super.loadMode(m,new XModeHandler(m.getName()){protected void error(String id,Object arg){System.err.println("LOAD_ERROR "+m.getName()+" "+id+" "+arg);}protected TokenMarker getTokenMarker(String n){var t=getMode(n);return t==null?null:t.getTokenMarker();}});}};
  var f=DocumentBuilderFactory.newInstance();f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd",false);
  var ms=f.newDocumentBuilder().parse(base.resolve("modes/catalog").toFile()).getElementsByTagName("MODE");
  for(int i=0;i<ms.getLength();i++){var e=(Element)ms.item(i);var m=new Mode(e.getAttribute("NAME").toLowerCase(Locale.ROOT));m.setProperty("file",base.resolve("modes").resolve(e.getAttribute("FILE")).toString());m.init();ModeProvider.instance.addMode(m);}
  int bad=0,checked=0;
  for(var m:ModeProvider.instance.getModes()){m.loadIfNecessary();var tm=m.getTokenMarker();
   String lc=(String)m.getProperty("lineComment"),cs=(String)m.getProperty("commentStart"),ce=(String)m.getProperty("commentEnd");
   if(lc!=null&&!lc.isBlank()){checked++;String line=lc+" hello";byte[] t=types(tm,line);int p=line.indexOf("hello");if(!comment(t[p])){bad++;System.out.println("LINE  "+m.getName()+" "+lc+" -> "+Token.tokenToString(t[p]));}}
   if(cs!=null&&ce!=null&&!cs.isBlank()){checked++;String line=cs+" hello "+ce;byte[] t=types(tm,line);int p=line.indexOf("hello");if(!comment(t[p])){bad++;System.out.println("BLOCK "+m.getName()+" "+cs+" "+ce+" -> "+Token.tokenToString(t[p]));}}
  }
  System.out.println("checked "+checked+", not comment: "+bad);
 }
}
