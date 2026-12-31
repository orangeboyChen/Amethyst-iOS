import com.nowcent.homelab.minecraftclient.performance.DepthBudget;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.core.Cursor3D;
import net.minecraft.util.SimpleBitStorage;

public final class CollisionScanCheck {
    private static void depth() {
        var b=new DepthBudget();
        int probes=0, gap=0;
        for (int i=0; i<50000; ++i) {
            if (!b.probe()) {
                if (i<48 || ++gap>23) throw new AssertionError("Missed depth probe");
                continue;
            }
            ++probes;
            gap=0;
            b.record(false);
        }
        if (probes>3500) throw new AssertionError("Unbounded probes");
        while (!b.probe()) {}
        for (int i=0; i<100; ++i) {
            b.record(true);
            if (!b.probe()) throw new AssertionError("Occlusion did not restore full testing");
        }
        System.out.println("PASS "+probes+" depth probes for 50000 visible draws, immediate reset on occlusion");
    }

    private static void contacts() {
        Random r=new Random(43);
        int hits=0;
        for (int bits=4; bits<=8; ++bits) {
            var grid=new SimpleBitStorage(bits,4096);
            int cell=3*256+3*16+3;
            long[] table={3,0,(4L<<16)|257,1,0,0,0,0,0,0};
            grid.set(cell,1);
            for (int i=0; i<10000; ++i) {
                int x=r.nextInt(12), z=r.nextInt(12), y=9+r.nextInt(7);
                table[4]=Double.doubleToRawLongBits(x/16.);
                table[6]=Double.doubleToRawLongBits(z/16.);
                table[7]=Double.doubleToRawLongBits((x+5)/16.);
                table[8]=Double.doubleToRawLongBits(y/16.);
                table[9]=Double.doubleToRawLongBits((z+5)/16.);
                double left=3+r.nextInt(12)/16., back=3+r.nextInt(12)/16.;
                double feet=3+y/16.;
                int h=feet+.25>=4 ? 4:3;
                boolean hit=left<3+(x+5)/16. && back<3+(z+5)/16. && left+.25>3+x/16. && back+.25>3+z/16.;
                int v=CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,h,3,left,feet,back);
                if (v!=(hit?1:0)) throw new AssertionError("Contact "+i);
                if (hit) {
                    var support=Shapes.box(x/16.,0,z/16.,(x+5)/16.,y/16.,(z+5)/16.).move(3,3,3);
                    var item=new AABB(left,feet,back,left+.25,feet+.25,back+.25);
                    if (Shapes.collide(Direction.Axis.Y,item,java.util.List.of(support),-.16)!=0)
                        throw new AssertionError("Engine failed to confirm support");
                    hits++;
                }
            }
            // Rotated shaft and motor bounds can be two ULPs off the
            // sixteenth grid. Reproduce the offset without quantizing it.
            double lo=Math.nextUp(Math.nextUp(3.0/16));
            double[] spindle={lo,lo,0,13.0/16,13.0/16,.875};
            for (int j=0; j<6; j++) table[4+j]=Double.doubleToRawLongBits(spindle[j]);
            if (CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,4,3,3.25,3.8125,3.25)!=1)
                throw new AssertionError("Rotated support");
            // A second overlapping box above the item must veto a hit.
            long[] pair=java.util.Arrays.copyOf(table,16);
            pair[2]=(4L<<16)|513;
            System.arraycopy(pair,4,pair,10,6);
            pair[14]=Double.doubleToRawLongBits(.9375);
            if (CollisionScan.contact(grid.getRaw(),bits,pair,2,2,2,3,4,3,3.25,3.8125,3.25)!=-1)
                throw new AssertionError("Second penetrating box");
            pair[14]=Double.doubleToRawLongBits(Double.NaN);
            if (CollisionScan.contact(grid.getRaw(),bits,pair,2,2,2,3,4,3,3.25,3.8125,3.25)!=-1)
                throw new AssertionError("Nonfinite box");
            table[4]=table[6]=Double.doubleToRawLongBits(.00125);
            table[7]=table[9]=Double.doubleToRawLongBits(.99875);
            table[8]=Double.doubleToRawLongBits(.8125);
            if (CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,4,3,3.25,3.8125,3.25)!=1)
                throw new AssertionError("Fractional face");
            grid.set(cell,0);
            if (CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,4,3,3.25,3.8125,3.25)!=0)
                throw new AssertionError("Removed support");
            grid.set(cell,2);
            if (CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,4,3,3.25,3.8125,3.25)!=-1)
                throw new AssertionError("Dynamic shape");
            grid.set(cell,1);
            if (CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,4,3,3.25,3.75,3.25)!=-1
                    || CollisionScan.contact(grid.getRaw(),bits,table,2,2,2,3,4,3,Double.NaN,3.8125,3.25)!=-1
                    || CollisionScan.contact(new long[2],bits,table,2,2,2,3,4,3,3.25,3.8125,3.25)!=-1
                    || CollisionScan.contact(grid.getRaw(),bits,new long[]{2,0,0xffff0101L},2,2,2,3,4,3,3.25,3.8125,3.25)!=-1)
                throw new AssertionError("Penetrating or invalid box");
            grid.set(15*256+3*16+3,1);
            table[8]=Double.doubleToRawLongBits(1);
            if (CollisionScan.contact(grid.getRaw(),bits,table,2,14,2,3,4,3,3.25,16,3.25)!=1 ||
                CollisionScan.contact(grid.getRaw(),bits,table,2,-2,2,3,4,3,3.25,0,3.25)!=0)
                throw new AssertionError("Section boundary");
        }
        System.out.println("PASS 50000 partial faces, "+hits+" hits, seam, removal, dynamic and malformed inputs");
    }

    private static void floor() {
        int checked = 0;
        Random random = new Random(38);
        for (int bits=4; bits<=8; ++bits) {
            SimpleBitStorage grid = new SimpleBitStorage(bits,4096);
            byte[] flags = {0,17,1,3,5};
            for (int test=0; test<10000; ++test) {
                int w = 3+random.nextInt(2), d = 3+random.nextInt(2);
                int x = random.nextInt(17-w), y = random.nextInt(13), z = random.nextInt(17-d);
                for (int k=0; k<d; ++k) for (int j=0; j<4; ++j) for (int i=0; i<w; ++i)
                    grid.set((y+j)*256+(z+k)*16+x+i, j==1 ? 1 : 0);
                int i=random.nextInt(w), j=random.nextInt(4), k=random.nextInt(d), id=random.nextInt(5);
                int faces=(i==0 || i==w-1 ? 1:0)+(j==0 || j==3 ? 1:0)+(k==0 || k==d-1 ? 1:0);
                grid.set((y+j)*256+(z+k)*16+x+i,id);
                boolean expected = switch (faces) {
                    case 0 -> j==1 ? id==1 : id==0;
                    case 1 -> id!=3;
                    case 2 -> id!=4;
                    default -> true;
                };
                if (CollisionScan.floor(grid.getRaw(),bits,flags,x,y,z,w,d)!=expected)
                    throw new AssertionError("Floor candidate " + test);
                checked++;
            }
            // A floor crossing a section seam must inspect both halves.
            SimpleBitStorage air = new SimpleBitStorage(bits,4096);
            for (int i=0; i<256; i++) grid.set(15*256+i,1);
            for (int i=0; i<256; i++) grid.set(14*256+i,0);
            if (!CollisionScan.floor(grid.getRaw(),bits,flags,4,14,2,4,3)
                || !CollisionScan.floor(air.getRaw(),bits,flags,4,-2,2,4,3))
                throw new AssertionError("Section seam");
            grid.set(15*256+3*16+5,0);
            if (CollisionScan.floor(grid.getRaw(),bits,flags,4,14,2,4,3)
                || CollisionScan.floor(air.getRaw(),bits,flags,4,-2,2,5,3)
                || CollisionScan.floor(new long[1],bits,flags,4,-2,2,4,3))
                throw new AssertionError("Missing floor or malformed query");
        }
        System.out.println("PASS " + checked + " native floor queries, partial supports, piston edges and section seams");
    }

    private static void dry() {
        Random r = new Random(311);
        int count = 0, dry = 0;
        for (int bits = 4; bits <= 8; ++bits) {
            SimpleBitStorage cells = new SimpleBitStorage(bits, 4096);
            byte[] flags = new byte[1 << bits];
            flags[1] = 7;  // dry solid
            flags[2] = 9;  // waterlogged
            for (int i = 0; i < 4096; ++i) cells.set(i, 1);
            // Probe all eight corners of both a small box and a full section.
            for (int size : new int[]{2,16}) {
                for (int corner = 0; corner < 8; ++corner) {
                    int cell = (size-1)*((corner&1) + ((corner&2)<<3) + ((corner&4)<<6));
                    cells.set(cell, 2);
                    if (CollisionScan.dry(cells.getRaw(), bits, flags, 0,0,0,size,size,size))
                        throw new AssertionError("wet corner " + corner);
                    cells.set(cell, 1);
                    if (!CollisionScan.dry(cells.getRaw(), bits, flags, 0,0,0,size,size,size))
                        throw new AssertionError("stale fluid");
                }
            }
            for (int i=3; i<flags.length; ++i) flags[i] = (byte)r.nextInt(16);
            for (int trial=0; trial<10000; ++trial) {
                int x = r.nextInt(16), y = r.nextInt(16), z = r.nextInt(16);
                int w = 1+r.nextInt(16-x), h = 1+r.nextInt(16-y), d = 1+r.nextInt(16-z);
                cells.set(r.nextInt(4096), r.nextInt(flags.length));
                boolean expected = true;
                for (int i=x; i<x+w; ++i) for (int j=y; j<y+h; ++j) for (int k=z; k<z+d; ++k)
                    if ((flags[cells.get(j*256+k*16+i)] & 8) != 0) expected = false;
                boolean actual = CollisionScan.dry(cells.getRaw(),bits,flags,x,y,z,w,h,d);
                if (actual != expected) throw new AssertionError("fluid mismatch at " + trial + "/" + bits);
                if (actual) ++dry;
                ++count;
            }
        }
        var raw = new long[256];
        raw[0] = 15;
        byte[] flags = {0,1};
        if (CollisionScan.dry(raw,4,flags,0,0,0,1,1,1)
                || CollisionScan.dry(raw,4,flags,-1,0,0,2,1,1)
                || CollisionScan.dry(raw,4,flags,15,0,0,2,1,1)
                || CollisionScan.dry(raw,4,flags,1,0,0,1,1,Integer.MAX_VALUE)
                || CollisionScan.dry(raw,4,flags,1,0,0,0,1,1)
                || CollisionScan.dry(raw,0,flags,1,0,0,1,1,1)
                || CollisionScan.dry(new long[255],4,flags,1,0,0,1,1,1))
            throw new AssertionError("invalid fluid input accepted");
        System.out.println("PASS "+count+" fluid boxes, "+dry+" dry, wet corners and invalid inputs");
    }

    public static void main(String[] args) {
        System.load(args[0]);
        contacts();
        depth();
        dry();
        floor();
        Random r = new Random(267);
        int tested = 0, clear = 0, cross = 0;
        for (int bits = 4; bits <= 8; bits++) {
            SimpleBitStorage[] chunks = new SimpleBitStorage[8];
            byte[][] flags = new byte[8][1<<bits];
            for (int j=0; j<8; j++) {
                var storage = chunks[j] = new SimpleBitStorage(bits,4096);
                for (int i=1; i<flags[j].length; i++)
                    flags[j][i] = (byte)(1 | (r.nextInt(4)==0 ? 2 : 0) | (r.nextInt(16)==0 ? 4 : 0) | (i&8));
                for (int i=0; i<4096; i++) if (r.nextInt(8)==0) storage.set(i,r.nextInt(1<<bits));
            }
            for (int trial=0; trial<20000; trial++) {
                // Negative coordinates and padded queries spanning up to eight sections.
                int x=r.nextInt(16)-16, y=r.nextInt(16)-16, z=r.nextInt(16)-16;
                int w=3+r.nextInt(6), h=3+r.nextInt(6), d=3+r.nextInt(6);
                int end=w*h*d, start=r.nextBoolean() ? 0 : r.nextInt(end+1);
                chunks[r.nextInt(8)].set(r.nextInt(4096), r.nextInt(1<<bits));
                Cursor3D cursor = new Cursor3D(x,y,z,x+w-1,y+h-1,z+d-1);
                int expected = end;
                for (int i=0; cursor.advance(); i++) {
                    if (i < start || cursor.getNextType()==3) continue;
                    int a=cursor.nextX(), b=cursor.nextY(), c=cursor.nextZ();
                    int section = (a>=0?1:0) | (b>=0?2:0) | (c>=0?4:0);
                    int id = chunks[section].get((b&15)*256+(c&15)*16+(a&15));
                    int f = flags[section][id];
                    boolean candidate = switch (cursor.getNextType()) {
                        case 0 -> id != 0;
                        case 1 -> (f&2)!=0;
                        default -> (f&4)!=0;
                    };
                    if (candidate) { expected=i; break; }
                }
                int actual=end, count=0;
                for (int cx=x>>4; cx<=(x+w-1)>>4; cx++)
                    for (int cy=y>>4; cy<=(y+h-1)>>4; cy++)
                        for (int cz=z>>4; cz<=(z+d-1)>>4; cz++) {
                            int j=(cx+1)+2*(cy+1)+4*(cz+1);
                            actual=Math.min(actual,CollisionScan.first(chunks[j].getRaw(),bits,flags[j],
                                x-16*cx,y-16*cy,z-16*cz,w,h,d,start));
                            count++;
                        }
                if (actual!=expected) throw new AssertionError(bits+" bits expected "+expected+" got "+actual);
                if (actual==end) clear++;
                if (count>1) cross++;
                tested++;
            }
        }
        // Exhaust the padded player volume. Suffocation predicates run
        // even for ordinary blocks on a boundary, except at the corners.
        int probes = 0;
        for (int a=0; a<4; a++) for (int b=0; b<5; b++) for (int c=0; c<4; c++) {
            var cells = new SimpleBitStorage(4,4096);
            cells.set(b*256+c*16+a,1);
            int faces = (a==0||a==3?1:0)+(b==0||b==4?1:0)+(c==0||c==3?1:0);
            int index = (c*5+b)*4+a;
            for (int start=0; start<=80; start++) {
                int expected = faces==3 || index<start ? 80 : index;
                int actual = CollisionScan.first(cells.getRaw(),4,new byte[]{0,7},0,0,0,4,5,4,start);
                if (actual!=expected) throw new AssertionError("suffocation boundary " + index);
                probes++;
            }
        }
        System.out.println("PASS " + probes + " player suffocation probes at faces, edges, corners and resumption");
        long[] raw = new long[256];
        byte[] flags = {0,1};
        raw[17] = 15L << 4; // interior at local x=1,y=1,z=1
        if (CollisionScan.first(raw,4,flags,0,0,0,3,3,3,0)!=-1 ||
            CollisionScan.first(raw,0,flags,0,0,0,3,3,3,0)!=-1 ||
            CollisionScan.first(raw,4,flags,0,0,0,3,3,3,28)!=-1 ||
            CollisionScan.first(new long[255],4,flags,0,0,0,3,3,3,0)!=-1)
            throw new AssertionError("Invalid palette or storage accepted");
        System.out.println("PASS "+tested+" packed scans, "+clear+" empty, "+cross+" cross-section, invalid inputs rejected");
    }
}
