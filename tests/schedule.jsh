import com.informallounge.temporaryend.Schedule;
import java.time.*;
// Run from the repo root after mvn package:
//   jshell --class-path target/classes tests/schedule.jsh
ZoneId NY = ZoneId.of("America/New_York");
ZonedDateTime t(String s) { return LocalDateTime.parse(s.replace(' ', 'T')).atZone(NY); }
int fails = 0;
void check(String name, Object got, Object want) { boolean ok = String.valueOf(got).equals(String.valueOf(want)); if (!ok) fails++; System.out.println((ok ? "PASS  " : "FAIL  ") + name + (ok ? "" : "   got " + got + " want " + want)); }
String f(ZonedDateTime z) { return z == null ? "null" : z.toLocalDateTime().toString().replace('T', ' ') + " " + z.getOffset(); }
var m = Schedule.parse("1 month", "2026-01-01 05:00", NY);
check("monthly: current on Dec 22", f(m.currentStart(t("2026-12-22 16:00"))), "2026-12-01 05:00 -05:00");
check("monthly: next on Dec 22", f(m.next(t("2026-12-22 16:00"))), "2027-01-01 05:00 -05:00");
check("monthly: 04:59 on Jan 1 is still December", f(m.currentStart(t("2027-01-01 04:59"))), "2026-12-01 05:00 -05:00");
check("monthly: 05:00 on Jan 1 is January", f(m.currentStart(t("2027-01-01 05:00"))), "2027-01-01 05:00 -05:00");
check("monthly: July keeps 05:00 local in EDT", f(m.next(t("2026-06-15 12:00"))), "2026-07-01 05:00 -04:00");
var w = Schedule.parse("1 week", "2026-01-03 05:00", NY);
check("weekly Saturday: next after Tue Dec 22", f(w.next(t("2026-12-22 16:00"))), "2026-12-26 05:00 -05:00");
var d = Schedule.parse("1 day", "2026-03-07 05:00", NY);
check("daily across DST start keeps 05:00", f(d.next(t("2026-03-07 06:00"))), "2026-03-08 05:00 -04:00");
var h = Schedule.parse("6 hours", "2026-01-01 00:00", NY);
check("6 hours: next after 13:10", f(h.next(t("2026-12-22 13:10"))), "2026-12-22 18:00 -05:00");
var mi = Schedule.parse("30 minutes", "2026-12-22 00:00", NY);
check("30 minutes: current at 13:59", f(mi.currentStart(t("2026-12-22 13:59"))), "2026-12-22 13:30 -05:00");
var e = Schedule.parse("1 month", "2026-01-31 05:00", NY);
check("31st anchor: Feb", f(e.start(1)), "2026-02-28 05:00 -05:00");
check("31st anchor: Mar is 31st again", f(e.start(2)), "2026-03-31 05:00 -04:00");
var q = Schedule.parse("3 months", "2026-01-01 05:00", NY);
check("quarterly: next after Dec 22", f(q.next(t("2026-12-22 16:00"))), "2027-01-01 05:00 -05:00");
check("quarterly: current on Dec 22", f(q.currentStart(t("2026-12-22 16:00"))), "2026-10-01 05:00 -04:00");
var fut = Schedule.parse("2 weeks", "2027-02-01 05:00", NY);
check("future start: no current cycle", fut.currentStart(t("2026-12-22 16:00")), null);
check("future start: next = start", f(fut.next(t("2026-12-22 16:00"))), "2027-02-01 05:00 -05:00");
var nv = Schedule.parse("never", "", NY);
check("never: next", nv.next(t("2026-12-22 16:00")), null);
check("never: current", nv.currentStart(t("2026-12-22 16:00")), null);
check("plural units", Schedule.parse("2 Days", "2026-01-01 05:00", NY).describe(), "every 2 days from 2026-01-01 05:00 America/New_York");
check("singular unit", m.describe(), "every 1 month from 2026-01-01 05:00 America/New_York");
for (String bad : new String[]{"monthly", "0 days", "2 fortnights", "x hours"}) { try { Schedule.parse(bad, "2026-01-01 05:00", NY); check("rejects '" + bad + "'", "accepted", "rejected"); } catch (IllegalArgumentException ex) { check("rejects '" + bad + "'", "rejected", "rejected"); } }
try { Schedule.parse("1 day", "Jan 1", NY); check("rejects bad start", "accepted", "rejected"); } catch (IllegalArgumentException ex) { check("rejects bad start", "rejected", "rejected"); }
// a long run of monthly resets: current always <= now < next
ZonedDateTime x = t("2026-01-01 05:00"); boolean mono = true;
for (int i = 0; i < 20000; i++) { x = x.plusMinutes(1913); var c = m.currentStart(x); var n = m.next(x); if (c.isAfter(x) || !n.isAfter(x) || !n.equals(m.start(0).plusMonths(java.time.temporal.ChronoUnit.MONTHS.between(m.start(0), c) + 1))) { mono = false; break; } }
check("20000 random times: current <= now < next", mono, true);
System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
/exit
