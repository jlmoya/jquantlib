/*
JQuantLib is Copyright (c) 2007, Richard Gomes

All rights reserved.

This source code is release under the BSD License.

JQuantLib includes code taken from QuantLib.

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

    Redistributions of source code must retain the above copyright notice,
    this list of conditions and the following disclaimer.

    Redistributions in binary form must reproduce the above copyright notice,
    this list of conditions and the following disclaimer in the documentation
    and/or other materials provided with the distribution.

    Neither the names of the copyright holders nor the names of the QuantLib
    Group and its contributors may be used to endorse or promote products
    derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND
CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES,
INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR
CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF
USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED
AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT
LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN
ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
POSSIBILITY OF SUCH DAMAGE.
*/
package org.jquantlib.math.matrixutilities.internal;

import org.jquantlib.lang.exceptions.LibraryException;

import java.util.Set;

/**
 * This is the base class for all accessors on top of chosen rows and columns
 *
 * @author Richard Gomes
 */
public abstract class MappedAddress implements Address {

    /** The rows and columns of the underlying storage, counted from 0. */
    protected final int[] ridx;
    protected final int[] cidx;
    protected final Set< Address.Flags > flags;
    protected final int rows;
    protected final int cols;
    protected final int offset;

    //
    // public methods
    //

    /**
     * @param ridx  the rows of the chained address
     * @param chain the address of the Matrix the rows and columns are chosen from
     * @param cidx  the columns of the chained address
     */
    protected MappedAddress(final int[] ridx, final Address chain, final int[] cidx) {
        this(ridx.clone(), cidx.clone(), chain.flags(), chain.rows(), chain.cols());
        final MappedAddress mapped = chain instanceof MappedAddress ? (MappedAddress) chain : null;
        for ( int i = 0; i < ridx.length; i++ ) {
            this.ridx[i] = mapped != null ? mapped.ridx[ridx[i] - offset] : chain.row0() + ridx[i];
        }
        for ( int i = 0; i < cidx.length; i++ ) {
            this.cidx[i] = mapped != null ? mapped.cidx[cidx[i] - offset] : chain.col0() + cidx[i];
        }
    }

    protected MappedAddress(final int[] ridx, final int[] cidx, final Set< Address.Flags > flags, final int rows,
            final int cols) {
        this.ridx = ridx;
        this.cidx = cidx;
        this.flags = flags;
        this.rows = rows;
        this.cols = cols;
        this.offset = isFortran() ? 1 : 0;
    }

    /** The indexes from the first (inclusive) to the last (exclusive). */
    public static int[] indexes(final int from, final int to) {
        final int[] result = new int[to - from];
        for ( int i = 0; i < result.length; i++ ) {
            result[i] = from + i;
        }
        return result;
    }

    //
    // implements Cloneable
    //

    @Override
    public MappedAddress clone() {
        try {
            return (MappedAddress) super.clone();
        } catch ( final Exception e ) {
            throw new LibraryException(e);
        }
    }

    //
    // implements Address
    //

    @Override
    public boolean isContiguous() {
        return false;
    }

    @Override
    public boolean isFortran() {
        return flags.contains(Address.Flags.FORTRAN);
    }

    @Override
    public Set< Address.Flags > flags() {
        return flags;
    }

    @Override
    public int rows() {
        return rows;
    }

    @Override
    public int cols() {
        return cols;
    }

    @Override
    public int row0() {
        return ridx[0] - offset;
    }

    @Override
    public int col0() {
        return cidx[0] - offset;
    }

    @Override
    public int base() {
        return ridx[0] * cols + cidx[0];
    }

    @Override
    public int last() {
        return ridx[ridx.length - 1] * cols + cidx[cidx.length - 1];
    }

}
