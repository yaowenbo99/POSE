package com.data.Do;

import com.data.Utils.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;

public final class DirectGaussianReference {
    private DirectGaussianReference() {}

    public static JSONObject compare(double[][] dataset, PixelSet approximation, List<RuntimeBreakdown.Pair> pairs, double weight, double epsilon) {
        long start=System.nanoTime();
        int width=approximation.getX_res(), height=approximation.getY_res();
        double[][] exact=new double[width][height];
        int[] contributions=new int[width];
        DataHandler handler=new DataHandler(dataset,width,height);
        JSONArray records=new JSONArray();
        for(RuntimeBreakdown.Pair pair:pairs) {
            long pairStart=System.nanoTime();
            int localWidth=pair.endX-pair.startX+1;
            RasterGrid grid=new RasterGrid(localWidth,height);
            for(int row=0;row<dataset.length;row++) {
                Cancellation.check();
                Interpolation.bresenhamLine(0,handler.mapY(row,pair.index),localWidth-1,handler.mapY(row,pair.index+1),grid::visit);
            }
            if(grid.getMass()!=pair.visits) throw new IllegalStateException("Reference pixel mass differs from POSE");
            int[] sourceX=new int[grid.getOccupied()],sourceY=new int[grid.getOccupied()];
            long[] counts=new long[grid.getOccupied()];
            int used=0;
            for(int x=0;x<localWidth;x++) for(int y=0;y<height;y++) if(grid.getCount(x,y)>0) {
                sourceX[used]=x; sourceY[used]=y; counts[used++]=grid.getCount(x,y);
            }
            for(int x=0;x<localWidth;x++) {
                contributions[pair.startX+x]++;
                for(int y=0;y<height;y++) {
                    Cancellation.check();
                    double sum=0.0, compensation=0.0;
                    for(int k=0;k<used;k++) {
                        if((k&1023)==0) Cancellation.check();
                        double dx=x-sourceX[k],dy=y-sourceY[k];
                        double value=counts[k]*Math.exp(-(dx*dx+dy*dy)/(2.0*pair.bandwidth*pair.bandwidth))-compensation;
                        double next=sum+value; compensation=(next-sum)-value; sum=next;
                    }
                    if(grid.getMass()>0) exact[pair.startX+x][y]+=weight*(sum/grid.getMass());
                }
            }
            records.put(new JSONObject().put("axis_pair",pair.index).put("pixel_visits",grid.getMass()).put("reference_ns",System.nanoTime()-pairStart));
        }
        double maximum=0, squared=0, absolute=0;
        int worstX=0,worstY=0; long above=0;
        for(int x=0;x<width;x++) for(int y=0;y<height;y++) {
            Cancellation.check();
            double error=Math.abs(approximation.getPixels()[x][y]-exact[x][y]);
            if(!Double.isFinite(error)) throw new ArithmeticException("Nonfinite reference error");
            if(error>maximum) { maximum=error; worstX=x; worstY=y; }
            if(error>epsilon*contributions[x]+1e-12*Math.max(1.0,Math.abs(exact[x][y]))) above++;
            absolute+=error; squared+=error*error;
        }
        long pixels=(long)width*height;
        return new JSONObject().put("reference","Direct full Gaussian sum over the pixel multiset, without cutoff")
                .put("validation_wall_ns",System.nanoTime()-start).put("axis_pairs",records)
                .put("compared_pixels",pixels).put("maximum_absolute_error",maximum).put("mean_absolute_error",absolute/pixels)
                .put("root_mean_square_error",Math.sqrt(squared/pixels)).put("worst_x",worstX).put("worst_y",worstY)
                .put("pixels_over_sum_error_budget",above).put("within_sum_error_budget",above==0)
                .put("budget_semantics","epsilon times the number of adjacent-pair contributions at each pixel; 1e-12 relative/absolute comparison slack")
                .put("excluded_from_runtimeBreak",true);
    }
}
