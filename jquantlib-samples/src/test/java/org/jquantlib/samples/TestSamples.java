package org.jquantlib.samples;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jfree.chart.JFreeChart;
import org.jfree.data.xy.XYDataset;
import org.junit.Test;

public class TestSamples {

    private final AllSamples samples;
    
    public TestSamples() {
        this.samples = new AllSamples();
    }
    
    @Test
    public void testCompleteSamples() {
        samples.runCompleteSamples();
    }
    
    @Test
    public void testPendingSamples() {
        final JFreeChart chart = SobolChartSample.createChart();
        final XYDataset data = chart.getXYPlot().getDataset();
        assertEquals(1, data.getSeriesCount());
        assertEquals(2500, data.getItemCount(0));
        for (int i = 0; i < data.getItemCount(0); i++) {
            final double x = data.getXValue(0, i);
            final double y = data.getYValue(0, i);
            assertTrue(x >= 0 && x < 1);
            assertTrue(y >= 0 && y < 1);
            assertTrue("coordinates come from consecutive Sobol draws", x != y);
        }
        assertEquals(800, chart.createBufferedImage(800, 570).getWidth());
    }

}
