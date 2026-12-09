package org.openl.binding.impl.cast;

import java.util.ArrayList;
import java.util.Objects;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.vm.IRuntimeEnv;

public final class CastsLinkageCast implements IOpenCast {

    private final IOpenCast[] casts;
    @Getter
    private int distance;

    public CastsLinkageCast(IOpenCast... casts) {
        this.casts = optimizeCasts(Objects.requireNonNull(casts, "casts cannot be null"));
        for (IOpenCast cast : this.casts) {
            var d = cast.getDistance();
            if (distance < d) {
                distance = d;
            }
        }
    }

    private IOpenCast[] optimizeCasts(IOpenCast[] casts) {
        var openCasts = new ArrayList<IOpenCast>();
        for (IOpenCast cast : casts) {
            if (cast == JavaIdentityCast.UP && !openCasts.isEmpty() && openCasts.getLast() == JavaIdentityCast.BOXING) {
                openCasts.set(openCasts.size() - 1, JavaIdentityCast.BOXING_UP);
            } else {
                openCasts.add(cast);
            }
        }
        return openCasts.toArray(new IOpenCast[0]);
    }

    @Override
    public Object convert(Object from) {
        return convert(from, null);
    }

    /** Converts the value by each cast in turn, during the same execution. */
    @Override
    public Object convert(Object from, @Nullable IRuntimeEnv env) {
        if (from == null) {
            return null;
        }
        var ret = from;
        for (IOpenCast cast : casts) {
            ret = cast.convert(ret, env);
        }

        return ret;
    }

    @Override
    public boolean isImplicit() {
        return false;
    }
}
