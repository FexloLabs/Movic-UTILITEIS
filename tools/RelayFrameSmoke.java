import java.io.*;
import java.util.*;
import java.util.zip.*;
public class RelayFrameSmoke {
 public static void main(String[] args)throws Exception {
  byte[] packet=new byte[80000];new Random(42).nextBytes(packet);
  var out=new ByteArrayOutputStream();SharedSessionRelay.writeFrame(out,new SharedSessionRelay.Frame(packet));
  byte[] wire=out.toByteArray();
  InputStream fragmented=new ByteArrayInputStream(wire){@Override public synchronized int read(byte[] b,int off,int len){return super.read(b,off,Math.min(len,1));}};
  if(!Arrays.equals(packet,SharedSessionRelay.readFrame(fragmented).body()))throw new AssertionError("Fragmented frame");
  var packed=new ByteArrayOutputStream();SharedSessionRelay.writeVar(packed,packet.length);
  try(var zipped=new DeflaterOutputStream(packed)){zipped.write(packet);}
  if(!Arrays.equals(packet,new SharedSessionRelay.Frame(packed.toByteArray()).data(256)))throw new AssertionError("Compressed frame");
  boolean rejected=false;try{SharedSessionRelay.readFrame(new ByteArrayInputStream(new byte[]{(byte)255,(byte)255,(byte)255,(byte)255,(byte)255,1}));}catch(IOException expected){rejected=true;}
  if(!rejected)throw new AssertionError("Oversized VarInt accepted");
  if(!SharedSessionRelay.Target.parse("[::1]:25566").host().equals("::1"))throw new AssertionError("IPv6 target");
  System.out.println("PASS: fragmented TCP frames, compression, oversized VarInt rejection, IPv6 target");
 }
}
