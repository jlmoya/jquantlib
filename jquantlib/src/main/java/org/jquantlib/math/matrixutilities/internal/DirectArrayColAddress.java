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

import java.util.EnumSet;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * This accessor provides contiguous addressing on column-arrays
 *
 * @author Richard Gomes
 * @see Array
 */
public class DirectArrayColAddress extends DirectAddress implements Address.ArrayAddress {

    //
    // public constructors
    //

    public DirectArrayColAddress(final double[] data, final int row0, final int row1, final Address chain,
            final int col, final Set< Address.Flags > flags, final boolean contiguous, final int rows, final int cols) {
        super(data, row0, row1, chain, col, col + 1, flags, contiguous, rows, cols);
    }

    //
    // implements ArrayAddress
    //

    // row0 and col0 already contain the chained address, so the new address must not add it again

    @Override
    public ArrayAddress toFortran() {
        return isFortran()
                ? this
                : new DirectArrayColAddress(data, row0, row1, null, col0, EnumSet.of(Address.Flags.FORTRAN),
                        contiguous, rows, cols);
    }

    @Override
    public ArrayAddress toJava() {
        return isFortran() ? new DirectArrayColAddress(data, row0 + 1, row1 + 1, null, col0 + 1,
                EnumSet.noneOf(Address.Flags.class), contiguous, rows, cols) : this;
    }

    @Override
    public ArrayOffset offset() {
        return new DirectArrayColAddressOffset(offset, offset);
    }

    @Override
    public ArrayOffset offset(final int index) {
        return new DirectArrayColAddressOffset(index, offset);
    }

    @Override
    public int op(final int index) {
        return (row0 + index) * cols + (col0 + offset);
    }

    //
    // implements Cloneable
    //

    @Override
    public DirectArrayColAddress clone() {
        try {
            return (DirectArrayColAddress) super.clone();
        } catch ( final Exception e ) {
            throw new LibraryException(e);
        }
    }

    //
    // private inner classes
    //

    private class DirectArrayColAddressOffset extends DirectAddressOffset implements Address.ArrayAddress.ArrayOffset {

        public DirectArrayColAddressOffset(final int row, final int col) {
            super.row = row0 + row;
            super.col = col0 + col;
        }

        //
        // implements Offset
        //

        @Override
        public int op() {
            return row * cols + col;
        }

        //
        // implements ArrayOffset
        //

        @Override
        public void setIndex(final int index) {
            super.row = row0 + index;
        }

        //
        // implements ListIterator
        //

        /** Fixed-size column view: structural mutation is not permitted (ListIterator contract). */
        @Override
        public void add(final Double e) {
            throw new UnsupportedOperationException("DirectArrayColAddress: cannot add to a fixed-size column view");
        }

        /** Fixed-size column view: structural mutation is not permitted (ListIterator contract). */
        @Override
        public void remove() {
            throw new UnsupportedOperationException("DirectArrayColAddress: cannot remove from a fixed-size column view");
        }

        @Override
        public int nextIndex() {
            return super.row == rows ? rows : super.row++;
        }

        @Override
        public int previousIndex() {
            return super.row == -1 ? -1 : super.row--;
        }

        @Override
        public boolean hasNext() {
            return super.row < row1 + offset;
        }

        @Override
        public boolean hasPrevious() {
            return super.row > row0 + offset;
        }

        @Override
        public Double next() {
            if ( !hasNext() )
                throw new NoSuchElementException();
            final double value = data[op()];
            super.row++;
            return value;
        }

        @Override
        public Double previous() {
            if ( !hasPrevious() )
                throw new NoSuchElementException();
            super.row--;
            return data[op()];
        }

        @Override
        public void set(final Double e) {
            final int idx = op();
            if ( (idx == -1) || (idx == rows) )
                throw new IllegalStateException();
            data[idx] = e;
        }

    }

}
