// Decompiles every function that references a string containing one of the needles (args, comma-separated).
// Output: one file per needle group in the folder given as the first argument.
import ghidra.app.decompiler.DecompInterface;
import ghidra.app.decompiler.DecompileResults;
import ghidra.app.script.GhidraScript;
import ghidra.program.model.data.StringDataInstance;
import ghidra.program.model.listing.Data;
import ghidra.program.model.listing.DataIterator;
import ghidra.program.model.listing.Function;
import ghidra.program.model.symbol.Reference;

import java.io.File;
import java.io.PrintWriter;
import java.util.LinkedHashSet;
import java.util.Set;

public class DumpByStrings extends GhidraScript {
    @Override
    public void run() throws Exception {
        String[] a = getScriptArgs();
        File out = new File(a[0]);
        out.mkdirs();
        String[] needles = a[1].split(",");
        DecompInterface dec = new DecompInterface();
        dec.openProgram(currentProgram);
        Set<Function> done = new LinkedHashSet<>();
        try (PrintWriter w = new PrintWriter(new File(out, "decomp.c"), "UTF-8")) {
            DataIterator it = currentProgram.getListing().getDefinedData(true);
            while (it.hasNext() && !monitor.isCancelled()) {
                Data d = it.next();
                StringDataInstance s = StringDataInstance.getStringDataInstance(d);
                if (s == StringDataInstance.NULL_INSTANCE) continue;
                String v = s.getStringValue();
                if (v == null) continue;
                String hit = null;
                for (String n : needles) if (v.contains(n)) { hit = n; break; }
                if (hit == null) continue;
                for (Reference r : getReferencesTo(d.getAddress())) {
                    Function f = getFunctionContaining(r.getFromAddress());
                    if (f == null) { w.println("// " + v + " <- " + r.getFromAddress() + " (no function)"); continue; }
                    w.println("// \"" + v + "\" used in " + f.getName() + " @ " + f.getEntryPoint());
                    if (!done.add(f)) continue;
                    DecompileResults res = dec.decompileFunction(f, 120, monitor);
                    w.println("// ===== " + f.getName() + " @ " + f.getEntryPoint());
                    w.println(res.decompileCompleted() ? res.getDecompiledFunction().getC() : "// decompile failed: " + res.getErrorMessage());
                    w.flush();
                }
            }
        }
        println("functions: " + done.size());
    }
}
