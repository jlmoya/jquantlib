package org.jquantlib.samples;

import java.awt.Color;

import javax.swing.JFrame;

import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.ui.ApplicationFrame;
import org.jfree.chart.ui.RectangleInsets;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;
import org.jfree.ui.RefineryUtilities;
import org.jquantlib.QL;
import org.jquantlib.math.randomnumbers.SobolRsg;

public class SobolChartSample implements Runnable {

    public static void main(final String[] args) {
        new SobolChartSample().run();
    }

    @Override
    public void run() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");

        final JFreeChart chart = createChart();
        final ApplicationFrame frame = new ApplicationFrame(chart.getTitle().getText());
        final ChartPanel panel = new ChartPanel(chart, true, true, true, false, true);
        panel.setPreferredSize(new java.awt.Dimension(800, 570));
        frame.setContentPane(panel);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.pack();
        RefineryUtilities.centerFrameOnScreen(frame);
        frame.setVisible(true);
    }

    static JFreeChart createChart() {
        final int samples = 500;
        final int dimension = 5;
        final SobolRsg sobol = new SobolRsg(dimension, 42);
        final XYSeriesCollection dataset = new XYSeriesCollection();
        final JFreeChart chart = ChartFactory.createScatterPlot("Sobol Chart Sample", "x", "y", dataset, PlotOrientation.VERTICAL, true, true, false);
        final XYPlot plot = (XYPlot) chart.getPlot();
        plot.setBackgroundPaint(Color.lightGray);
        plot.setDomainGridlinePaint(Color.white);
        plot.setRangeGridlinePaint(Color.white);
        plot.setAxisOffset(new RectangleInsets(4, 4, 4, 4));

        dataset.removeAllSeries();
        final XYSeries series = new XYSeries("Series");
        for (int count=0; count<samples; count++) {
            for (int i=0; i<dimension; i++) {
                final double[] sequence1 = sobol.nextSequence().value();
                final double[] sequence2 = sobol.nextSequence().value();
                series.add(sequence1[i], sequence2[i]);
            }
        }
        dataset.addSeries(series);
        return chart;
    }
}
