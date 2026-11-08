import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.*;
public class ServerPackHttpFixture {
 public static void main(String[] args)throws Exception {
  Path root=Path.of(args[0]);Files.createDirectories(root);Path zip=root.resolve("pack.zip");
  String meta="{\"pack\":{\"description\":\"Local resource-pack acceptance test\",\"min_format\":[75,0],\"max_format\":[75,0]}}";
  try(var out=new ZipOutputStream(Files.newOutputStream(zip))){out.putNextEntry(new ZipEntry("pack.mcmeta"));out.write(meta.getBytes(StandardCharsets.UTF_8));out.closeEntry();}
  byte[] body=Files.readAllBytes(zip);String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(body));
  AtomicInteger downloads=new AtomicInteger();
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),4);
  server.createContext("/pack.zip",exchange->{try{exchange.getResponseHeaders().set("Content-Type","application/zip");exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);int count=downloads.incrementAndGet();Files.writeString(root.resolve("downloads"),Integer.toString(count));}finally{exchange.close();}});
  server.start();
  Properties p=new Properties();p.setProperty("url","http://127.0.0.1:"+server.getAddress().getPort()+"/pack.zip");p.setProperty("sha1",sha);
  try(var out=Files.newOutputStream(root.resolve("ready.properties"))){p.store(out,null);}
  System.out.println("Local test pack ready, port "+server.getAddress().getPort());
  try{while(!Files.exists(root.resolve("stop")))Thread.sleep(100);}finally{server.stop(0);}
 }
}
