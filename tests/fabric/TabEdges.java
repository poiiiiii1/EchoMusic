package cn.echo.fabric;

import java.util.function.IntBinaryOperator;

/** Check the blank parts of all three left-hand colour cards during the slide. */
final class TabEdges {
    static int seam(IntBinaryOperator pixel,int left,int top,int width,int height){
        double sx=width/1040.,sy=height/672.;
        int peak=0;
        for(int x=left+(int)(241*sx);x<left+268*sx;x++){
            int total=0;
            for(int row:new int[]{204,300,396}){
                int y=top+(int)(row*sy);
                for(int j=-2;j<=2;j++)
                    total+=Math.abs(sum(pixel.applyAsInt(x,y+j))-sum(pixel.applyAsInt(x-1,y+j)));
            }
            peak=Math.max(peak,total/15);
        }
        if(peak>12)throw new AssertionError("Vertical seam through colour cards, RGB step "+peak);
        return peak;
    }
    private static int sum(int c){return (c&255)+(c>>>8&255)+(c>>>16&255);}
}
