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
import org.jquantlib.math.matrixutilities.Matrix;

import java.util.EnumSet;
import java.util.Set;

/**
 * This accessor provides indexed addressing on matrices
 * <p>
 * By indexed access we mean that there's an index which maps a contiguous addressing onto another another data
 * structure, where some elements are included whilst some not.
 *
 * @author Richard Gomes
 * @see Matrix
 */
public class MappedMatrixAddress extends MappedAddress implements Address.MatrixAddress {

    public MappedMatrixAddress(final int[] ridx, final Address.MatrixAddress chain, final int[] cidx) {
        super(ridx, chain, cidx);
    }

    private MappedMatrixAddress(final MappedMatrixAddress other, final Set< Address.Flags > flags) {
        super(other.ridx, other.cidx, flags, other.rows, other.cols);
    }

    //
    // implements MatrixAddress
    //

    @Override
    public MatrixAddress toFortran() {
        return isFortran() ? this : new MappedMatrixAddress(this, EnumSet.of(Address.Flags.FORTRAN));
    }

    @Override
    public MatrixAddress toJava() {
        return isFortran() ? new MappedMatrixAddress(this, EnumSet.noneOf(Address.Flags.class)) : this;
    }

    @Override
    public MatrixOffset offset() {
        return new MappedMatrixAddressOffset(offset, offset);
    }

    @Override
    public MatrixOffset offset(final int row, final int col) {
        return new MappedMatrixAddressOffset(row, col);
    }

    @Override
    public int op(final int row, final int col) {
        return ridx[row - offset] * cols + cidx[col - offset];
    }

    //
    // implements Cloneable
    //

    @Override
    public MappedMatrixAddress clone() {
        try {
            return (MappedMatrixAddress) super.clone();
        } catch ( final Exception e ) {
            throw new LibraryException(e);
        }
    }

    //
    // private inner classes
    //

    private class MappedMatrixAddressOffset implements Address.MatrixAddress.MatrixOffset {

        private int row;
        private int col;

        public MappedMatrixAddressOffset(final int row, final int col) {
            this.row = row;
            this.col = col;
        }

        @Override
        public void nextRow() {
            row++;
        }

        @Override
        public void nextCol() {
            col++;
        }

        @Override
        public void prevRow() {
            row--;
        }

        @Override
        public void prevCol() {
            col--;
        }

        @Override
        public void setRow(final int row) {
            this.row = row;
        }

        @Override
        public void setCol(final int col) {
            this.col = col;
        }

        @Override
        public int op() {
            return MappedMatrixAddress.this.op(row, col);
        }

    }

}
