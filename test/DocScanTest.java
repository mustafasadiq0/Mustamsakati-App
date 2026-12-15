import org.mustamsakati.app.core.Core;
import org.mustamsakati.app.core.DocScan;
public class DocScanTest {
  static int pass=0, fail=0;
  static void eq(String n,Object a,Object b){ if(a==null?b==null:a.equals(b)) pass++; else {fail++; System.out.println("FAIL "+n+" got="+a+" exp="+b);} }
  static String mrzPassport(String num,String birth,String exp){ // build valid TD3 line2
    String n=(num+"<<<<<<<<<").substring(0,9);
    String l=n+DocScan.checkDigit(n)+"IRQ"+birth+DocScan.checkDigit(birth)+"M"+exp+DocScan.checkDigit(exp)+"<<<<<<<<<<<<<<"+"0";
    return l+DocScan.checkDigit(l.substring(0,10)+l.substring(13,20)+l.substring(21,43)); }
  public static void main(String[] a){
    long today=Core.parse("2026-12-13");
    // ICAO 9303 specimen passport (expiry 2012-04-15)
    DocScan.Result r=DocScan.scan("PASSPORT\nP<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F1204159ZE184226B<<<<<10",today);
    eq("icao td3 expiry",r.expiry,"2012-04-15"); eq("icao td3 checked",r.checked,true); eq("icao num",r.number,"L898902C3"); eq("icao type",r.type,"passport");
    // ICAO TD1 specimen
    r=DocScan.scan("I<UTOD231458907<<<<<<<<<<<<<<<\n7408122F1204159UTO<<<<<<<<<<<6\nERIKSSON<<ANNA<MARIA<<<<<<<<<<",today);
    eq("icao td1 expiry",r.expiry,"2012-04-15"); eq("td1 checked",r.checked,true); eq("td1 num",r.number,"D23145890"); eq("td1 type",r.type,"national_id");
    // Iraqi-style passport with OCR noise: spaces, « for <, O for 0 in date
    String l2=mrzPassport("A12345678","850310","310520");
    String noisy=l2.replace("<","«").replace("310520","31O52O").replaceAll("(.{11})","$1 ");
    r=DocScan.scan("جمهورية العراق جواز سفر\nP<IRQALJUMAILY<<MUSTAFA<<<<<<<<<<<<<<<<<<<<<\n"+noisy,today);
    eq("noisy td3 expiry",r.expiry,"2031-05-20"); eq("noisy checked",r.checked,true); eq("noisy num",r.number,"A12345678");
    // Wrong check digit -> still found but unchecked
    String bad=l2.substring(0,27)+((l2.charAt(27)-'0'+1)%10)+l2.substring(28);
    r=DocScan.scan("P<IRQX<<Y<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<<\n"+bad,today);
    eq("bad check found",r.expiry,"2031-05-20"); eq("bad check unchecked",r.checked,false);
    // Printed dates with keywords (Arabic, d/m/y)
    r=DocScan.scan("اجازة السوق\nتاريخ الاصدار: 12/03/2022\nتاريخ النفاذ: 11/03/2032\nتاريخ الولادة 05/07/1990",today);
    eq("driving expiry",r.expiry,"2032-03-11"); eq("driving issue",r.issue,"2022-03-12"); eq("driving type",r.type,"driving"); eq("kw source",r.source,DocScan.SRC_KEYWORD);
    // Arabic-Indic digits
    r=DocScan.scan("سنوية السيارة صالحة لغاية ١٥/٠٨/٢٠٢٧",today);
    eq("arabic digits",r.expiry,"2027-08-15"); eq("vehicle type",r.type,"vehicle");
    // English month names
    r=DocScan.scan("RESIDENCE CARD\nDate of issue 01 JAN 2025\nDate of expiry 31 DEC 2029",today);
    eq("en month expiry",r.expiry,"2029-12-31"); eq("en month issue",r.issue,"2025-01-01");
    // y/m/d
    r=DocScan.scan("Expiry: 2028/10/05",today); eq("ymd",r.expiry,"2028-10-05");
    // Arabic month names
    r=DocScan.scan("تنتهي في 20 آذار 2029",today); eq("arabic month",r.expiry,"2029-03-20");
    // Bank card MM/YY
    r=DocScan.scan("VISA DEBIT\n4111 1111 1111 1111\nVALID THRU 09/28",today); eq("card mmyy",r.expiry,"2028-09-30"); eq("card type",r.type,"bank_card");
    // No keyword: latest future date, birth excluded
    r=DocScan.scan("تاريخ الولادة 01/01/2040\n03/02/2024\n04/05/2030",today); eq("guess latest",r.expiry,"2030-05-04"); eq("guess source",r.source,DocScan.SRC_GUESS);
    // Nothing
    r=DocScan.scan("صورة بلا تواريخ",today); eq("none",r.found(),false);
    // Invalid date ignored
    r=DocScan.scan("تاريخ الانتهاء 31/02/2030",today); eq("invalid",r.found(),false);
    System.out.println("docscan tests pass="+pass+" fail="+fail); System.exit(fail==0?0:1);
  }}
